package hu.bme.sch.cmsch.component.news

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/news")
@ConditionalOnBean(NewsComponent::class)
class NewsController(
    repo: NewsRepository,
    component: NewsComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<NewsEntity>(
    "news",
    NewsEntity::class, ::NewsEntity,
    "Hír", "Hírek",
    "A oldalon megjelenő hírek kezelése.",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_NEWS,
    createPermission = StaffPermissions.PERMISSION_CREATE_NEWS,
    editPermission =   StaffPermissions.PERMISSION_EDIT_NEWS,
    deletePermission = StaffPermissions.PERMISSION_DELETE_NEWS,

    createEnabled = true,
    editEnabled   = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "newspaper",
    adminMenuPriority = 1,

    searchSettings = calculateSearchSettings<NewsEntity>(false)
)
