package hu.bme.sch.cmsch.component.bounty

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/bounty-registrations")
@ConditionalOnBean(BountyComponent::class)
class BountyRegistrationController(
    repo: BountyRegistrationRepository,
    component: BountyComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<BountyRegistrationEntity>(
    "bounty-registrations",
    BountyRegistrationEntity::class, ::BountyRegistrationEntity,
    "Regisztráció", "Regisztrációk",
    "A Fejvadászat regisztrációk listája (regisztrálni a QR olvasóval lehet)",

    services,
    repo,
    component,

    showPermission = StaffPermissions.PERMISSION_SHOW_BOUNTY_REGISTRATIONS,
    createPermission = StaffPermissions.PERMISSION_CREATE_BOUNTY_REGISTRATIONS,
    editPermission = StaffPermissions.PERMISSION_EDIT_BOUNTY_REGISTRATIONS,
    deletePermission = StaffPermissions.PERMISSION_DELETE_BOUNTY_REGISTRATIONS,

    createEnabled = true,
    editEnabled = true,
    deleteEnabled = true,
    importEnabled = false,
    exportEnabled = true,

    adminMenuIcon = "how_to_reg",
    adminMenuPriority = 1,

    searchSettings = calculateSearchSettings<BountyRegistrationEntity>(false)
)
