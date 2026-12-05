package hu.bme.sch.cmsch.component.sheets

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/sheets")
@ConditionalOnBean(SheetsComponent::class)
class SheetsController(
    repo: SheetsRepository,
    component: SheetsComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<SheetsEntity>(
    "sheets",
    SheetsEntity::class, ::SheetsEntity,
    "Integráció", "Integrációk",
    "Itt tudod kezelni az aktív Google Sheets integrációkat. Létrehozáshoz használd a varázslót a kiválasztott komponensben!",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_SHEETS,
    createPermission = StaffPermissions.PERMISSION_CREATE_SHEETS,
    editPermission =   StaffPermissions.PERMISSION_EDIT_SHEETS,
    deletePermission = StaffPermissions.PERMISSION_DELETE_SHEETS,

    createEnabled = true,
    editEnabled   = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "integration_instructions",
    adminMenuPriority = 1,

    searchSettings = calculateSearchSettings<SheetsEntity>(false)
)
