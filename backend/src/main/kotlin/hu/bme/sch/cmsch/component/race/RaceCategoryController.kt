package hu.bme.sch.cmsch.component.race

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/race-categories")
@ConditionalOnBean(RaceComponent::class)
class RaceCategoryController(
    repo: RaceCategoryRepository,
    component: RaceComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<RaceCategoryEntity>(
    "race-categories",
    RaceCategoryEntity::class, ::RaceCategoryEntity,
    "Kategória", "Mérés kategóriák",
    "Időmérés extra kategóriái",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_RACE_CATEGORY,
    createPermission = StaffPermissions.PERMISSION_CREATE_RACE_CATEGORY,
    editPermission =   StaffPermissions.PERMISSION_EDIT_RACE_CATEGORY,
    deletePermission = StaffPermissions.PERMISSION_DELETE_RACE_CATEGORY,

    createEnabled = true,
    editEnabled   = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "category",
    adminMenuPriority = 4,

    searchSettings = calculateSearchSettings<RaceCategoryEntity>(false)
)
