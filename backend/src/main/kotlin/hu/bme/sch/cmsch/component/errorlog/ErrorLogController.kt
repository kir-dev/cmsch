package hu.bme.sch.cmsch.component.errorlog

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/errorlog")
@ConditionalOnBean(ErrorLogComponent::class)
class ErrorLogController(
    repo: ErrorLogRepository,
    component: ErrorLogComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<ErrorLogEntity>(
    "errorlog",
    ErrorLogEntity::class, ::ErrorLogEntity,
    "Hibaüzenet", "Hibaüzenetek",
    "A jelentett hibaüzenetek megtekintése",

    services,
    repo,
    component,

    showPermission = StaffPermissions.PERMISSION_SHOW_ERROR_LOG,
    createPermission = ImplicitPermissions.PERMISSION_NOBODY,
    editPermission = ImplicitPermissions.PERMISSION_NOBODY,
    deletePermission = StaffPermissions.PERMISSION_DELETE_ERROR_LOG,

    createEnabled = false,
    editEnabled = false,
    deleteEnabled = true,
    importEnabled = false,
    exportEnabled = true,

    adminMenuIcon = "error",
    adminMenuPriority = 1,
    searchSettings = calculateSearchSettings<ErrorLogEntity>(true)
)
