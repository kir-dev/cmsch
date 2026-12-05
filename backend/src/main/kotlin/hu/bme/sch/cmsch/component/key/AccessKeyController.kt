package hu.bme.sch.cmsch.component.key

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/access-key")
@ConditionalOnBean(AccessKeyComponent::class)
class AccessKeyController(
    repo: AccessKeyRepository,
    component: AccessKeyComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<AccessKeyEntity>(
    "access-key",
    AccessKeyEntity::class, ::AccessKeyEntity,
    "Hozzáférési kulcs", "Hozzáférési kulcsok",
    "Ezekkel a kulcsokkal lehet hozzáférést adni csoportokhoz (group) és szerepekhez (role).",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_ACCESS_KEYS,
    createPermission = StaffPermissions.PERMISSION_CREATE_ACCESS_KEYS,
    editPermission =   StaffPermissions.PERMISSION_EDIT_ACCESS_KEYS,
    deletePermission = StaffPermissions.PERMISSION_DELETE_ACCESS_KEYS,

    createEnabled = true,
    editEnabled = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "key",
    adminMenuPriority = 1,

    searchSettings = calculateSearchSettings<AccessKeyEntity>(false)
)
