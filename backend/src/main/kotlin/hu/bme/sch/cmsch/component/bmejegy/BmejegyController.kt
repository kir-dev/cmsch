package hu.bme.sch.cmsch.component.bmejegy

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/bmejegy-tickets")
@ConditionalOnBean(BmejegyComponent::class)
class BmejegyController(
    repo: BmejegyRecordRepository,
    component: BmejegyComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<BmejegyRecordEntity>(
    "bmejegy-tickets",
    BmejegyRecordEntity::class, ::BmejegyRecordEntity,
    "Jegy", "Jegyek",
    "Ebben a menüben a szinkronizált Bmejegy példányok láthatóak. Az értékek módosíthatóak, mert " +
            "csak az új példányokat húzza be a szinkronizáló mindig.",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_BME_TICKET,
    createPermission = StaffPermissions.PERMISSION_CREATE_BME_TICKET,
    editPermission =   StaffPermissions.PERMISSION_EDIT_BME_TICKET,
    deletePermission = StaffPermissions.PERMISSION_DELETE_BME_TICKET,

    createEnabled = true,
    editEnabled = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "local_activity",
    adminMenuPriority = 1,

    searchSettings = calculateSearchSettings<BmejegyRecordEntity>(false)
)
