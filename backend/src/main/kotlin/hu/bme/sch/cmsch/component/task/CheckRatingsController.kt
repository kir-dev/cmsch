package hu.bme.sch.cmsch.component.task

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.SimpleEntityPage
import hu.bme.sch.cmsch.dto.virtual.CheckRatingVirtualEntity
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/check-ratings")
@ConditionalOnBean(TaskComponent::class)
class CheckRatingsController(
    private val submittedRepository: SubmittedTaskRepository,
    component: TaskComponent,
    services: EntityPageServices,
) : SimpleEntityPage<CheckRatingVirtualEntity>(
    "check-ratings",
    CheckRatingVirtualEntity::class, ::CheckRatingVirtualEntity,
    "Pontok ellenőrzése", "Pontok ellenőrzése",
    "Itt azok a beadások láthatóak amik eltérnek a beadásra adható max ponttól vagy a 0 ponttól.",

    services,
    { submittedRepository.findAllByScoreGreaterThanAndApprovedIsTrue(0)
        .filter { it.score != (it.task?.maxScore ?: 0) }
        .map { CheckRatingVirtualEntity(it.id, it.groupName, it.score, it.task?.maxScore ?: 0) } },

    permission = StaffPermissions.PERMISSION_EDIT_TASKS,

    component,

    adminMenuIcon = "fact_check",
    adminMenuPriority = 4,
)
