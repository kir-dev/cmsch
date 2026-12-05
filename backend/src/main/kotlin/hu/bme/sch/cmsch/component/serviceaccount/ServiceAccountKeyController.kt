package hu.bme.sch.cmsch.component.serviceaccount

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/service-account")
@ConditionalOnBean(ServiceAccountComponent::class)
class ServiceAccountKeyController(
    repo: ServiceAccountKeyRepository,
    component: ServiceAccountComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<ServiceAccountKeyEntity>(
    "service-account",
    ServiceAccountKeyEntity::class, ::ServiceAccountKeyEntity,
    "API kulcs", "API kulcsok",
    "Automatizált hozzáféréshez API kulcsok",

    services,
    repo,
    component,

    showPermission = ImplicitPermissions.PERMISSION_SUPERUSER_ONLY,
    createPermission = ImplicitPermissions.PERMISSION_SUPERUSER_ONLY,
    editPermission = ImplicitPermissions.PERMISSION_SUPERUSER_ONLY,
    deletePermission = ImplicitPermissions.PERMISSION_SUPERUSER_ONLY,

    createEnabled = true,
    editEnabled = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "lock",
    adminMenuPriority = 1,

    searchSettings = calculateSearchSettings<ServiceAccountKeyEntity>(false)
)
