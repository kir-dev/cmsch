package hu.bme.sch.cmsch.component.gallery

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/gallery")
@ConditionalOnBean(GalleryComponent::class)
class GalleryController(
    repo: GalleryRepository,
    component: GalleryComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<GalleryEntity>(
    "gallery",
    GalleryEntity::class, ::GalleryEntity,
    "Kép", "Galéria",
    "A rendezvény galériájának kezelése.",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_GALLERY,
    createPermission = StaffPermissions.PERMISSION_CREATE_GALLERY,
    editPermission =   StaffPermissions.PERMISSION_EDIT_GALLERY,
    deletePermission = StaffPermissions.PERMISSION_DELETE_GALLERY,

    createEnabled = true,
    editEnabled = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "collections",
    adminMenuPriority = 1,
    searchSettings = calculateSearchSettings<GalleryEntity>(true)
)
