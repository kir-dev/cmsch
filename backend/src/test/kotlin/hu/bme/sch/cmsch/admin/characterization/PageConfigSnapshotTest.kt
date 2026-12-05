package hu.bme.sch.cmsch.admin.characterization

import hu.bme.sch.cmsch.admin.dashboard.DashboardPage
import hu.bme.sch.cmsch.component.ComponentApiBase
import hu.bme.sch.cmsch.controller.admin.ButtonAction
import hu.bme.sch.cmsch.controller.admin.ControlAction
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.SearchSettings
import hu.bme.sch.cmsch.controller.admin.TwoDeepEntityPage
import hu.bme.sch.cmsch.service.AdminMenuService
import hu.bme.sch.cmsch.service.PermissionValidator
import org.junit.jupiter.api.Test
import org.springframework.aop.support.AopUtils
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping
import kotlin.reflect.KClass

/**
 * V2: dumps the configuration of every admin page bean (entity pages, settings pages, dashboards), the admin menu
 * registry and the admin route table, and compares it with a snapshot. Constructor-plumbing refactors must leave
 * this byte-identical.
 */
class PageConfigSnapshotTest : AdminTestSupport() {

    @Autowired
    lateinit var adminMenuService: AdminMenuService

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    lateinit var handlerMapping: RequestMappingHandlerMapping

    @Test
    fun entityPagesMatchSnapshot() {
        val out = StringBuilder()
        wac.getBeansOfType(OneDeepEntityPage::class.java).values
            .sortedBy { it.view }
            .forEach { page -> dumpEntityPage(out, page) }
        Snapshots.assertMatches("page-config/entity-pages.txt", out.toString())
    }

    @Test
    fun settingsPagesMatchSnapshot() {
        val out = StringBuilder()
        wac.getBeansOfType(ComponentApiBase::class.java).values
            .sortedBy { it.component.component }
            .forEach { page ->
                out.appendLine("== settings ${page.component.component}")
                listOf(
                    "permissionToShow", "componentCategoryName", "componentMenuName", "componentMenuIcon",
                    "componentMenuPriority", "insertComponentCategory", "componentCategory", "docsTitle",
                ).forEach { out.appendLine("  $it: ${render(readField(page, it))}") }
                val docs = readField(page, "documentationMarkdown") as String?
                out.appendLine("  documentationMarkdown: ${docs?.let { "sha=" + Snapshots.shortHash(it) + " len=" + it.length }}")
            }
        Snapshots.assertMatches("page-config/settings-pages.txt", out.toString())
    }

    @Test
    fun dashboardsMatchSnapshot() {
        val out = StringBuilder()
        wac.getBeansOfType(DashboardPage::class.java).values
            .sortedBy { it.view }
            .forEach { page ->
                out.appendLine("== dashboard ${page.view} (${targetClass(page).simpleName})")
                listOf(
                    "title", "description", "wide", "showPermission",
                    "adminMenuCategory", "adminMenuIcon", "adminMenuPriority", "ignoreFromMenu",
                ).forEach { out.appendLine("  $it: ${render(readField(page, it))}") }
            }
        Snapshots.assertMatches("page-config/dashboards.txt", out.toString())
    }

    @Test
    fun adminMenuMatchesSnapshot() {
        val out = StringBuilder()
        @Suppress("UNCHECKED_CAST")
        val categories = readField(adminMenuService, "categories") as Map<String, Any>
        @Suppress("UNCHECKED_CAST")
        val entries = readField(adminMenuService, "entries") as Map<String, List<Any>>
        (categories.keys + entries.keys).toSortedSet().forEach { key ->
            out.appendLine("== category $key: ${categories[key]?.let { render(it) } ?: "<not registered>"}")
            entries[key].orEmpty()
                .map { entry ->
                    listOf("title", "icon", "target", "priority", "showPermission")
                        .joinToString(" | ") { render(readField(entry, it)) }
                }
                .sorted()
                .forEach { out.appendLine("  $it") }
        }
        Snapshots.assertMatches("page-config/admin-menu.txt", out.toString())
    }

    @Test
    fun adminRoutesMatchSnapshot() {
        val routes = handlerMapping.handlerMethods.keys.flatMap { info ->
            val methods = info.methodsCondition.methods.map { it.name }.ifEmpty { listOf("ANY") }
            val patterns = info.pathPatternsCondition?.patternValues ?: info.patternValues
            patterns.filter { it.startsWith("/admin") }
                .flatMap { pattern -> methods.map { "$it $pattern" } }
        }.toSortedSet()
        Snapshots.assertMatches("page-config/admin-routes.txt", routes.joinToString("\n", postfix = "\n"))
    }

    private fun dumpEntityPage(out: StringBuilder, page: OneDeepEntityPage<*>) {
        out.appendLine("== entity-page ${page.view} (${targetClass(page).simpleName}, ${baseKind(page)})")
        listOf(
            "classType", "titleSingular", "titlePlural", "description",
            "showPermission", "createPermission", "editPermission", "deletePermission",
            "showEnabled", "createEnabled", "editEnabled", "deleteEnabled", "importEnabled", "exportEnabled",
            "duplicateEnabled", "adminMenuCategory", "adminMenuIcon", "adminMenuPriority", "ignoreFromMenu",
            "searchSettings",
        ).forEach { out.appendLine("  $it: ${render(readField(page, it))}") }
        @Suppress("UNCHECKED_CAST")
        val mapping = readField(page, "entitySourceMapping") as Map<String, Any>
        out.appendLine("  entitySourceMapping: ${mapping.keys.sorted()}")
        if (page is TwoDeepEntityPage<*, *>) {
            listOf("viewPermission", "viewEnabled", "innerSearchSettings")
                .forEach { out.appendLine("  $it: ${render(readField(page, it))}") }
            renderActions(out, "outerControlActions", readField(page, "outerControlActions"))
        }
        renderActions(out, "controlActions", readField(page, "controlActions"))
        renderActions(out, "buttonActions", readField(page, "buttonActions"))
    }

    private fun renderActions(out: StringBuilder, name: String, actions: Any?) {
        out.appendLine("  $name:")
        (actions as List<*>).forEach { out.appendLine("    - ${render(it)}") }
    }

    private fun baseKind(page: OneDeepEntityPage<*>) = when {
        page is TwoDeepEntityPage<*, *> -> "TwoDeep"
        page.javaClass.superclass.simpleName == "SimpleEntityPage" ||
            generateSequence(targetClass(page)) { it.superclass }.any { it.simpleName == "SimpleEntityPage" } -> "Simple"
        else -> "OneDeep"
    }

    companion object {
        fun targetClass(bean: Any): Class<*> = AopUtils.getTargetClass(bean)

        fun readField(target: Any, name: String): Any? {
            var type: Class<*>? = target.javaClass
            while (type != null) {
                val field = type.declaredFields.firstOrNull { it.name == name }
                if (field != null) {
                    field.isAccessible = true
                    return field.get(target)
                }
                type = type.superclass
            }
            return "<no field $name>"
        }

        fun render(value: Any?): String = when (value) {
            null -> "null"
            is String -> "\"$value\""
            is PermissionValidator -> "perm(${value.permissionString.ifEmpty { "<empty>" }})"
            is KClass<*> -> value.simpleName ?: value.toString()
            is Class<*> -> value.simpleName
            is ControlAction -> "control(${value.name} | ${value.endpoint} | ${value.icon} | ${render(value.permission)} | " +
                "order=${value.order} | newPage=${value.newPage} | usage=\"${value.usageString}\" | basic=${value.basic})"
            is ButtonAction -> "button(${value.name} | ${value.target} | ${render(value.permission)} | order=${value.order} | " +
                "${value.icon} | primary=${value.primary} | newPage=${value.newPage})"
            // the column order comes from Class.declaredMethods, which is unspecified, so it is sorted here
            is SearchSettings -> "search(columns=${value.rows.zip(value.displayNames).sortedBy { it.first }}, fuzzy=${value.fuzzy})"
            else -> value.toString()
        }
    }
}
