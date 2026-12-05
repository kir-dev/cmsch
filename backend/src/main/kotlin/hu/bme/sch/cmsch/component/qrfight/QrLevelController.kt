package hu.bme.sch.cmsch.component.qrfight

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/qr-levels")
@ConditionalOnBean(QrFightComponent::class)
class QrLevelController(
    repo: QrLevelRepository,
    component: QrFightComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<QrLevelEntity>(
    "qr-levels",
    QrLevelEntity::class, ::QrLevelEntity,
    "Szint", "Szintek",
    "QR Fight szintek hozzáadása és szerkesztése",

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

    adminMenuIcon = "apartment",
    adminMenuPriority = 1,

    searchSettings = calculateSearchSettings<QrLevelEntity>(false)
)
