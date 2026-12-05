package hu.bme.sch.cmsch.component.admission

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/admission-entries")
@ConditionalOnBean(AdmissionComponent::class)
class AdmissionController(
    repo: AdmissionEntryRepository,
    component: AdmissionComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<AdmissionEntryEntity>(
    "admission-entries",
    AdmissionEntryEntity::class, ::AdmissionEntryEntity,
    "Belépés log", "Belépés logok",
    "Az összes rögzített beléptetés",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_ADMISSIONS,
    createPermission = StaffPermissions.PERMISSION_CREATE_ADMISSIONS,
    editPermission =   StaffPermissions.PERMISSION_EDIT_ADMISSIONS,
    deletePermission = StaffPermissions.PERMISSION_DELETE_ADMISSIONS,

    createEnabled = true,
    editEnabled   = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "fact_check",
    adminMenuPriority = 3,
    searchSettings = calculateSearchSettings<AdmissionEntryEntity>(true)
)
