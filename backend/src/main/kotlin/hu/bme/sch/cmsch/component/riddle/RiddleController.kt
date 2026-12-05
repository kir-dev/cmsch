package hu.bme.sch.cmsch.component.riddle

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/riddles")
@ConditionalOnBean(RiddleComponent::class)
class RiddleController(
    repo: RiddleEntityRepository,
    component: RiddleComponent,
    services: EntityPageServices,
    private val riddleCacheManager: RiddleCacheManager
) : OneDeepEntityPage<RiddleEntity>(
    "riddles",
    RiddleEntity::class, ::RiddleEntity,
    "Riddle", "Riddleök",
    "Képrejtvények kezelése.",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_RIDDLES,
    createPermission = StaffPermissions.PERMISSION_CREATE_RIDDLES,
    editPermission =   StaffPermissions.PERMISSION_EDIT_RIDDLES,
    deletePermission = StaffPermissions.PERMISSION_DELETE_RIDDLES,

    createEnabled = true,
    editEnabled   = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "task",
    adminMenuPriority = 1,

    searchSettings = calculateSearchSettings<RiddleEntity>(false)
) {

    override fun onEntityChanged(entity: RiddleEntity) {
        riddleCacheManager.resetCache(persistMapping = false, overrideMappings = false)
    }

    override fun onImported() {
        riddleCacheManager.resetCache(persistMapping = false, overrideMappings = false)
    }

}
