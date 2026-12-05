package hu.bme.sch.cmsch.admin.characterization

import hu.bme.sch.cmsch.admin.characterization.PageConfigSnapshotTest.Companion.readField
import hu.bme.sch.cmsch.component.login.CmschUserPrincipal
import hu.bme.sch.cmsch.controller.admin.ButtonAction
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.TwoDeepEntityPage
import hu.bme.sch.cmsch.model.IdentifiableEntity
import hu.bme.sch.cmsch.repository.EntityPageDataSource
import hu.bme.sch.cmsch.util.transaction
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.http.HttpMethod
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.web.servlet.MvcResult
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request
import org.springframework.web.method.HandlerMethod
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping

/**
 * V3 + V4: calls every admin route and records what happens: status, view or redirect, model attribute names
 * (plus the values of a few scalar attributes), a hash of the normalized HTML, and the audit log rows written.
 *
 * - GET routes are called as three personas (superuser, limited staff, staff without permissions).
 * - POST routes are called only as the staff user without permissions (no body), which characterizes the
 *   permission checks without changing data. Routes that skip the check may still act; see [SKIPPED_POST].
 * - State-changing GET routes are skipped and listed as such, see [SKIPPED_GET].
 *
 * The normalized HTML of every page is written to build/characterization/html/ for manual diffing, and the time of
 * every call to build/characterization/timings/.
 *
 * A request that leaves a transaction bound to the thread is marked `LEAKED-TRANSACTION` and the transaction is
 * discarded, so it cannot swallow the writes (audit rows) of later requests.
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AdminRouteSnapshotTest : AdminTestSupport() {

    @Autowired
    lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    lateinit var handlerMapping: RequestMappingHandlerMapping

    @Test
    fun getRoutesAsSuperuser() = sweep("superuser", superuser, HttpMethod.GET)

    @Test
    fun getRoutesAsLimitedStaff() = sweep("staff-limited", staffLimited, HttpMethod.GET)

    @Test
    fun getRoutesAsStaffWithoutPermissions() = sweep("staff-none", staffNone, HttpMethod.GET)

    @Test
    fun postRoutesAsStaffWithoutPermissions() = sweep("staff-none", staffNone, HttpMethod.POST)

    private data class Route(val method: HttpMethod, val pattern: String, val handler: HandlerMethod)

    private fun adminRoutes(method: HttpMethod): List<Route> =
        handlerMapping.handlerMethods.flatMap { (info, handler) ->
            val methods = info.methodsCondition.methods.map { HttpMethod.valueOf(it.name) }.ifEmpty { listOf(HttpMethod.GET) }
            val patterns = info.pathPatternsCondition?.patternValues ?: info.patternValues
            patterns.filter { it.startsWith("/admin") }
                .flatMap { pattern -> methods.filter { it == method }.map { Route(it, pattern, handler) } }
        }.sortedBy { it.pattern }

    private fun sweep(personaName: String, persona: CmschUserPrincipal, method: HttpMethod) {
        val out = StringBuilder()
        val timings = mutableListOf<Pair<Long, String>>()
        for (route in adminRoutes(method)) {
            val skipped = if (method == HttpMethod.GET) SKIPPED_GET[route.pattern] else SKIPPED_POST[route.pattern]
            if (skipped != null) {
                out.appendLine("${route.method} ${route.pattern} -> SKIPPED ($skipped)")
                continue
            }
            val url = expand(route)
            val start = System.nanoTime()
            out.appendLine("${route.method} $url -> ${call(personaName, persona, route.method, url)}")
            timings += (System.nanoTime() - start) / 1_000_000 to url
        }
        Snapshots.writeArtifact(
            "timings/${method.name().lowercase()}-$personaName.txt",
            timings.sortedByDescending { it.first }.joinToString("\n") { "${it.first} ms  ${it.second}" },
        )
        Snapshots.assertMatches("routes/${method.name().lowercase()}-$personaName.txt", out.toString())
    }

    private fun call(personaName: String, persona: CmschUserPrincipal, method: HttpMethod, url: String): String {
        val auditBefore = lastAuditId()
        val result = StringBuilder()
        try {
            val builder = request(method, url).with(asUser(persona))
            if (method != HttpMethod.GET) builder.with(csrf())
            val mvcResult = mvc.perform(builder).andReturn()
            result.append(describe(personaName, method, url, mvcResult))
        } catch (e: Throwable) {
            var root: Throwable = e
            while (root.cause != null && root.cause !== root) root = root.cause!!
            result.append("EXCEPTION ${root.javaClass.simpleName}: ${root.message?.lineSequence()?.firstOrNull()?.let(Normalizer::normalize)?.take(200)}")
        }
        if (TransactionLeaks.cleanUp()) result.append(" LEAKED-TRANSACTION")
        auditSince(auditBefore).forEach { row ->
            result.append("\n    audit: ${row.level} | ${row.component} | ${Normalizer.normalize(row.content)}")
        }
        return result.toString()
    }

    private fun describe(personaName: String, method: HttpMethod, url: String, mvcResult: MvcResult): String {
        val response = mvcResult.response
        val mav = mvcResult.modelAndView
        val parts = mutableListOf<String>("${response.status}")
        response.redirectedUrl?.let { parts += "redirect=${Normalizer.normalize(it)}" }
        response.forwardedUrl?.let { parts += "forward=$it" }
        if (mav != null) {
            mav.viewName?.let { if (!it.startsWith("redirect:")) parts += "view=$it" }
            val model = mav.model.filterKeys { !it.startsWith("org.springframework.") }
            parts += "model=${model.keys.sorted()}"
            SCALAR_ATTRIBUTES.forEach { key ->
                val value = model[key]
                if (value != null && (value is String || value is Number || value is Boolean))
                    parts += "$key=${Normalizer.normalize(value.toString()).replace("\n", "\\n").take(120)}"
            }
        }
        val contentType = response.contentType
        val body = response.contentAsString
        if (body.isNotEmpty()) {
            val normalized = Normalizer.normalize(body)
            val volatile = VOLATILE_CONTENT.any { url.startsWith(it) }
            parts += "type=${contentType?.substringBefore(";")}"
            parts += if (volatile) "body=<volatile>" else "body=${Snapshots.shortHash(normalized)}"
            val extension = if (contentType?.contains("html") == true) "html" else "txt"
            Snapshots.writeArtifact("html/$personaName/${method.name().lowercase()}${fileName(url)}.$extension", normalized)
        }
        response.getHeader("Content-Disposition")?.let { parts += "disposition=${Normalizer.normalize(it)}" }
        return parts.joinToString(" ")
    }

    private fun fileName(url: String) = url.replace(Regex("[^A-Za-z0-9_-]"), "_")

    /** Fills path variables with ids that exist in the seeded database where possible. */
    private fun expand(route: Route): String {
        val bean = route.handler.bean.let { if (it is String) wac.getBean(it) else it }
        var url = route.pattern
        if (url.contains("{id}")) {
            val id = when {
                bean is TwoDeepEntityPage<*, *> && route.pattern.contains("/view/{id}") ->
                    firstId(readField(bean, "outerDataSource"))
                bean is OneDeepEntityPage<*> -> firstId(readField(bean, "dataSource"))
                else -> null
            }
            url = url.replace("{id}", (id ?: 1).toString())
        }
        if (url.contains("{entity}") && bean is OneDeepEntityPage<*>) {
            @Suppress("UNCHECKED_CAST")
            val entityName = (readField(bean, "buttonActions") as List<ButtonAction>)
                .firstOrNull { it.target.startsWith("entity/") }?.target?.removePrefix("entity/")
            url = url.replace("{entity}", entityName ?: "unknown")
        }
        return url.replace(Regex("\\{[^}]+}"), "1")
    }

    /** Runs inside a read-only transaction, like the overview pages do, so leaky data sources stay contained. */
    private fun firstId(dataSource: Any?): Int? = try {
        transactionManager.transaction(readOnly = true) {
            @Suppress("UNCHECKED_CAST")
            (dataSource as EntityPageDataSource<IdentifiableEntity, Int>).findAll().minOfOrNull { it.id }
        }
    } catch (_: Exception) {
        null
    }

    companion object {
        val SCALAR_ATTRIBUTES = listOf(
            "title", "view", "permission", "error", "editMode", "duplicateMode", "readOnly", "entityMode", "gradeMode",
            "id", "card", "message", "wide", "importEnabled", "exportEnabled",
        )

        /** Routes whose body depends on what earlier tests did (audit rows, logged errors). */
        val VOLATILE_CONTENT = listOf(
            "/admin/control/auditlog",
            "/admin/control/errorlog",
        )

        /** GET routes that change data or call external services; never called by the sweep. */
        val SKIPPED_GET = mapOf(
            "/admin/control/component/bmejegy/action/clean" to "state-changing GET",
            "/admin/control/component/qrFight/execute-towers" to "state-changing GET",
            "/admin/control/debug-dashboard/headers" to "prints request headers",
            "/admin/control/forms/refresh/{id}" to "calls Google Sheets",
            "/admin/control/group-toplist/refresh" to "state-changing GET",
            "/admin/control/user-toplist/refresh" to "state-changing GET",
            "/admin/control/locations/refresh" to "state-changing GET",
            "/admin/control/permission-groups-assign/{permissionGroupId}/add/{userId}" to "state-changing GET",
            "/admin/control/permission-groups-for-users/{permissionGroupId}/remove/{userId}" to "state-changing GET",
            "/admin/control/settings/relog" to "changes the session user",
            "/admin/control/files/cdn/**" to "wildcard path",
            "/admin/control/files/delete/**" to "wildcard path",
        )

        /** POST routes skipped even for the staff user without permissions. */
        val SKIPPED_POST = mapOf(
            "/admin/control/files/delete/**" to "wildcard path",
        )
    }
}
