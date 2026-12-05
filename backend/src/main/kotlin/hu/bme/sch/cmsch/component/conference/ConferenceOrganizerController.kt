package hu.bme.sch.cmsch.component.conference

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/conference-organizer")
@ConditionalOnBean(ConferenceComponent::class)
class ConferenceOrganizerController(
    repo: ConferenceOrganizerRepository,
    component: ConferenceComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<ConferenceOrganizerEntity>(
    "conference-organizer",
    ConferenceOrganizerEntity::class, ::ConferenceOrganizerEntity,
    "Rendező", "Rendezők",
    "Konferencia rendezői",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_CONFERENCE,
    createPermission = StaffPermissions.PERMISSION_CREATE_CONFERENCE,
    editPermission =   StaffPermissions.PERMISSION_EDIT_CONFERENCE,
    deletePermission = StaffPermissions.PERMISSION_DELETE_CONFERENCE,

    createEnabled = true,
    editEnabled   = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "person",
    adminMenuPriority = 5,

    searchSettings = calculateSearchSettings<ConferenceOrganizerEntity>(false)
)
