package hu.bme.sch.cmsch.component.proto

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/proto")
@ConditionalOnBean(ProtoComponent::class)
class ProtoController(
    repo: ProtoRepository,
    component: ProtoComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<ProtoEntity>(
    "proto",
    ProtoEntity::class, ::ProtoEntity,
    "Válasz", "Válaszok",
    "Bizonyos lekérésre milyen választ adjon az oldal. Az API a /api/proto/** alatt érhető el.",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_PROTO,
    createPermission = StaffPermissions.PERMISSION_CREATE_PROTO,
    editPermission =   StaffPermissions.PERMISSION_EDIT_PROTO,
    deletePermission = StaffPermissions.PERMISSION_DELETE_PROTO,

    createEnabled = true,
    editEnabled   = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "http",
    adminMenuPriority = 1,

    searchSettings = calculateSearchSettings<ProtoEntity>(false)
)
