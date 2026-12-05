package hu.bme.sch.cmsch.component.debt

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import hu.bme.sch.cmsch.util.getUser
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/debts")
@ConditionalOnBean(DebtComponent::class)
class SoldProductController(
    repo: SoldProductRepository,
    component: DebtComponent,
    private val clock: TimeService,
    services: EntityPageServices,
) : OneDeepEntityPage<SoldProductEntity>(
    "debts",
    SoldProductEntity::class, ::SoldProductEntity,
    "Tranzakció", "Tranzakciók",
    "Az összes eladásból származó tranzakciók.",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_DEBTS,
    createPermission = ImplicitPermissions.PERMISSION_NOBODY,
    editPermission =   StaffPermissions.PERMISSION_EDIT_DEBTS,
    deletePermission = StaffPermissions.PERMISSION_DELETE_DEBTS,

    createEnabled = false,
    editEnabled   = true,
    deleteEnabled = true,
    importEnabled = false,
    exportEnabled = true,

    adminMenuIcon = "sync_alt",
    adminMenuPriority = 2,

    searchSettings = calculateSearchSettings<SoldProductEntity>(false)
) {

    override fun onEntityPreSave(entity: SoldProductEntity, auth: Authentication): Boolean {
        val date = clock.getTimeInSeconds()
        val user = auth.getUser()
        entity.log = "${entity.log} '${user.userName}'(${user.id}) changed [shipped: ${entity.shipped}, payed: ${entity.payed}, finished: ${entity.finsihed}] at $date;"
        return true
    }

}
