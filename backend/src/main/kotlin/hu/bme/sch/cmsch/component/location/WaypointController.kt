package hu.bme.sch.cmsch.component.location

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/waypoints")
@ConditionalOnBean(LocationComponent::class)
class WaypointController(
    repo: WaypointRepository,
    component: LocationComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<WaypointEntity>(
    "waypoints",
    WaypointEntity::class, ::WaypointEntity,
    "Jelző", "Jelzők",
    "Fix pontok a térképen",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_LOCATIONS,
    createPermission = StaffPermissions.PERMISSION_CREATE_LOCATIONS,
    editPermission =   StaffPermissions.PERMISSION_EDIT_LOCATIONS,
    deletePermission = StaffPermissions.PERMISSION_DELETE_LOCATIONS,

    createEnabled = true,
    editEnabled   = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "push_pin",
    adminMenuPriority = 6,

    searchSettings = calculateSearchSettings<WaypointEntity>(false)
)
