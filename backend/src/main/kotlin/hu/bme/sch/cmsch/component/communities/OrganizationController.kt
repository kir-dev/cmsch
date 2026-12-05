package hu.bme.sch.cmsch.component.communities

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/organization")
@ConditionalOnBean(CommunitiesComponent::class)
class OrganizationController(
    repo: OrganizationRepository,
    component: CommunitiesComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<OrganizationEntity>(
    "organization",
    OrganizationEntity::class, ::OrganizationEntity,
    "Reszort", "Reszortok",
    "Reszortok kezelése",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_COMMUNITIES,
    createPermission = StaffPermissions.PERMISSION_CREATE_COMMUNITIES,
    editPermission =   StaffPermissions.PERMISSION_EDIT_COMMUNITIES,
    deletePermission = StaffPermissions.PERMISSION_DELETE_COMMUNITIES,

    createEnabled = true,
    editEnabled = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "category",
    adminMenuPriority = 2,

    searchSettings = calculateSearchSettings<OrganizationEntity>(false)
)
