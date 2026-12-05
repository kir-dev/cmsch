package hu.bme.sch.cmsch.controller.admin

import hu.bme.sch.cmsch.admin.OverviewBuilder
import hu.bme.sch.cmsch.component.ComponentBase
import hu.bme.sch.cmsch.model.IdentifiableEntity
import hu.bme.sch.cmsch.repository.EntityPageDataSource
import hu.bme.sch.cmsch.service.*
import hu.bme.sch.cmsch.util.getUser
import hu.bme.sch.cmsch.util.transaction
import jakarta.annotation.PostConstruct
import org.springframework.security.core.Authentication
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import java.util.function.Supplier
import kotlin.reflect.KClass

abstract class TwoDeepEntityPage<OUTER : IdentifiableEntity, INNER: IdentifiableEntity>(
    view : String,
    outerClassType: KClass<OUTER>,
    innerClassType: KClass<INNER>,
    innerSupplier: Supplier<INNER>,
    titleSingular: String,
    titlePlural: String,
    description: String,

    services: EntityPageServices,
    private val outerDataSource: EntityPageDataSource<OUTER, Int>,
    innerDataSource: EntityPageDataSource<INNER, Int>,
    component: ComponentBase,
    entitySourceMapping: Map<String, (INNER?) -> List<String>> =
        mapOf(Nothing::class.simpleName!! to { listOf() }),

    showPermission: PermissionValidator,
    createPermission: PermissionValidator,
    editPermission: PermissionValidator,
    deletePermission: PermissionValidator,
    internal val viewPermission: PermissionValidator = showPermission,

    showEnabled: Boolean = true,
    createEnabled: Boolean = false,
    editEnabled: Boolean = false,
    deleteEnabled: Boolean = false,
    importEnabled: Boolean = true,
    exportEnabled: Boolean = true,
    duplicateEnabled: Boolean = createEnabled,
    private val viewEnabled: Boolean = true,

    adminMenuCategory: String? = null,
    adminMenuIcon: String = "check_box_outline_blank",
    adminMenuPriority: Int = 1,
    ignoreFromMenu: Boolean = false,

    private val outerControlActions: MutableList<ControlAction> = mutableListOf(),
    innerControlActions: MutableList<ControlAction> = mutableListOf(),
    buttonActions: MutableList<ButtonAction> = mutableListOf(),
    private val innerSearchSettings: SearchSettings? = null,
): OneDeepEntityPage<INNER>(
    view,
    innerClassType,
    innerSupplier,
    titleSingular,
    titlePlural,
    description,

    services,
    innerDataSource,
    component,
    entitySourceMapping,

    showPermission,
    createPermission,
    editPermission,
    deletePermission,

    showEnabled,
    createEnabled,
    editEnabled,
    deleteEnabled,
    importEnabled,
    exportEnabled,
    duplicateEnabled,

    adminMenuCategory,
    adminMenuIcon,
    adminMenuPriority,
    ignoreFromMenu,

    innerControlActions,
    buttonActions,
) {

    private val outerDescriptor = OverviewBuilder(outerClassType)

    @PostConstruct
    fun initOuter() {
        if (viewEnabled) {
            outerControlActions.add(
                ControlAction(
                    "Megnyitás",
                    "view/{id}",
                    "double_arrow",
                    showPermission,
                    100,
                    usageString = "Kategória megnyitása",
                    basic = true
                )
            )
        }
    }

    @GetMapping("")
    override fun view(model: Model, auth: Authentication): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (showPermission.validate(user).not()) {
            return forbidden(model, user, "GET /$view", showPermission)
        }

        val columns = outerDescriptor.getColumns()
        val overview = transactionManager.transaction(readOnly = true) { fetchOuterOverview() }
        val rows = outerDescriptor.getTableData(overview)
        val result = renderOverview(model, user, columns, rows, outerControlActions, null, withSearchSettings = false)
        model.addAttribute("permissionShow",
            if (viewEnabled && viewPermission != ImplicitPermissions.PERMISSION_NOBODY)
                viewPermission.permissionString
            else null)
        model.addAttribute("permissionDelete", null)

        return result
    }

    @GetMapping("/view/{id}")
    fun view(model: Model, auth: Authentication, @PathVariable id: Int): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (viewPermission.validate(user).not()) {
            return forbidden(model, user, "GET /$view/view/$id", viewPermission)
        }

        if (!viewEnabled)
            return "redirect:/admin/control/$view"

        val columns = descriptor.getColumns()
        val overview = transactionManager.transaction(readOnly = true) { filterOverview(user, fetchSublist(id)) }
        val rows = descriptor.getTableData(overview)
        // Purge deletes every inner row, not just this sub-list, so it is only offered on the outer list
        return renderOverview(model, user, columns, rows, controlActions, innerSearchSettings,
            buttons = buttonActions.filter { it.target != "purge" })
    }

    open fun fetchOuterOverview(): Iterable<OUTER> {
        return outerDataSource.findAll()
    }

    abstract fun fetchSublist(id: Int): Iterable<INNER>

}
