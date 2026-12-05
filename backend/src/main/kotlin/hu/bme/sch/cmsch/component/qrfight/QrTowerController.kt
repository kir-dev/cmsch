package hu.bme.sch.cmsch.component.qrfight

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/qr-towers")
@ConditionalOnBean(QrFightComponent::class)
class QrTowerController(
    repo: QrTowerRepository,
    component: QrFightComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<QrTowerEntity>(
    "qr-towers",
    QrTowerEntity::class, ::QrTowerEntity,
    "Torony", "Tornyok",
    "QR Fight toronyok hozzáadása és szerkesztése",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_QR_FIGHT,
    createPermission = StaffPermissions.PERMISSION_CREATE_QR_FIGHT,
    editPermission =   StaffPermissions.PERMISSION_EDIT_QR_FIGHT,
    deletePermission = StaffPermissions.PERMISSION_DELETE_QR_FIGHT,

    createEnabled = true,
    editEnabled   = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "cell_tower",
    adminMenuPriority = 2,

    searchSettings = calculateSearchSettings<QrTowerEntity>(false)
)
