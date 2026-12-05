package hu.bme.sch.cmsch.component.support

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/support-schedule")
@ConditionalOnBean(SupportComponent::class)
class SupportScheduleAdminController(
    repo: SupportScheduleRepository,
    component: SupportComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<SupportScheduleEntity>(
    "support-schedule",
    SupportScheduleEntity::class, ::SupportScheduleEntity,
    "Beosztás", "Ügyfélszolgálat beosztás",
    "Ügyfélszolgálatos beosztás kezelése - ki mikor érhető el a megkeresések megválaszolásához.",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_SUPPORT_THREADS,
    createPermission = StaffPermissions.PERMISSION_MAKE_SCHEDULE,
    editPermission =   StaffPermissions.PERMISSION_MAKE_SCHEDULE,
    deletePermission = StaffPermissions.PERMISSION_MAKE_SCHEDULE,

    createEnabled = true,
    editEnabled   = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "schedule",
    adminMenuPriority = 2,
    searchSettings = calculateSearchSettings<SupportScheduleEntity>(false)
)
