package hu.bme.sch.cmsch.component.riddle

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/riddle-categories")
@ConditionalOnBean(RiddleComponent::class)
class RiddleCategoryController(
    repo: RiddleCategoryRepository,
    component: RiddleComponent,
    services: EntityPageServices,
    private val riddleCacheManager: RiddleCacheManager
) : OneDeepEntityPage<RiddleCategoryEntity>(
    "riddle-categories",
    RiddleCategoryEntity::class, ::RiddleCategoryEntity,
    "Riddle Kategória", "Riddle Kategóriák",
    "Képrejtvény kategóriák kezelése.",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_RIDDLE_CATEGORIES,
    createPermission = StaffPermissions.PERMISSION_CREATE_RIDDLE_CATEGORIES,
    editPermission =   StaffPermissions.PERMISSION_EDIT_RIDDLE_CATEGORIES,
    deletePermission = StaffPermissions.PERMISSION_DELETE_RIDDLE_CATEGORIES,

    createEnabled = true,
    editEnabled   = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "category",
    adminMenuPriority = 2,

    searchSettings = calculateSearchSettings<RiddleCategoryEntity>(false)
) {

    override fun onEntityChanged(entity: RiddleCategoryEntity) {
        riddleCacheManager.resetCache(persistMapping = false, overrideMappings = false)
    }

}
