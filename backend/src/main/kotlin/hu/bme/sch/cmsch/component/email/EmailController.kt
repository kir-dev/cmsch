package hu.bme.sch.cmsch.component.email

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/email-templates")
@ConditionalOnBean(EmailComponent::class)
class EmailController(
    repo: EmailTemplateRepository,
    component: EmailComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<EmailTemplateEntity>(
    "email-templates",
    EmailTemplateEntity::class, ::EmailTemplateEntity,
    "Email sablon", "Email sablonok",
    "Email sablonok amiket az oldal különböző komponensei tudnak használni.",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_EVENTS,
    createPermission = StaffPermissions.PERMISSION_CREATE_EVENTS,
    editPermission =   StaffPermissions.PERMISSION_EDIT_EVENTS,
    deletePermission = StaffPermissions.PERMISSION_DELETE_EVENTS,

    createEnabled = true,
    editEnabled = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "mail",
    adminMenuPriority = 1,
    searchSettings = calculateSearchSettings<EmailTemplateEntity>(true)
)
