package hu.bme.sch.cmsch.component.task

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/task-categories")
@ConditionalOnBean(TaskComponent::class)
class TaskCategoryController(
    repo: TaskCategoryRepository,
    component: TaskComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<TaskCategoryEntity>(
    "task-categories",
    TaskCategoryEntity::class, ::TaskCategoryEntity,
    "Feladat Kategória", "Feladat kategóriák",
    "Feladatok kategóriájának kezelése. A feladatok javítására használd a \"Feladatok értékelése\" menüt!",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_TASK_CATEGORIES,
    createPermission = StaffPermissions.PERMISSION_CREATE_TASK_CATEGORIES,
    editPermission =   StaffPermissions.PERMISSION_EDIT_TASK_CATEGORIES,
    deletePermission = StaffPermissions.PERMISSION_DELETE_TASK_CATEGORIES,

    createEnabled = true,
    editEnabled   = true,
    deleteEnabled = true,
    importEnabled = true,
    exportEnabled = true,

    adminMenuIcon = "category",
    adminMenuPriority = 2,

    searchSettings = calculateSearchSettings<TaskCategoryEntity>(false)
)
