package hu.bme.sch.cmsch.component.communities

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.repository.ManualRepository
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping
import java.util.Optional


@Controller
@RequestMapping("/admin/control/tinder-answer")
@ConditionalOnBean(CommunitiesComponent::class)
class TinderAnswerController(
    val tinderService: TinderService,
    repo: TinderAnswerRepository,
    component: CommunitiesComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<TinderAnswerEntity>(
    "tinder-answer",
    TinderAnswerEntity::class, ::TinderAnswerEntity,
    "Tinder válasz", "Tinder válaszok",
    "Tinder válaszok kezelése",

    services,
    object: ManualRepository<TinderAnswerEntity, Int>(){
        override fun findAll(): MutableIterable<TinderAnswerEntity> {
            return repo.findAllWithUserIdNotNull()
        }
        override fun findById(id: Int): Optional<TinderAnswerEntity> {
            return repo.findById(id)
        }
        override fun delete(entity: TinderAnswerEntity) {
            repo.delete(entity)
        }
        override fun deleteAll() {
            // Only the users' answers are listed here, the communities' answers must stay
            repo.deleteAll(repo.findAllWithUserIdNotNull())
        }
    },
    component,

    showPermission = StaffPermissions.PERMISSION_SHOW_COMMUNITIES,
    createPermission = StaffPermissions.PERMISSION_CREATE_COMMUNITIES,
    editPermission = StaffPermissions.PERMISSION_EDIT_COMMUNITIES,
    deletePermission = StaffPermissions.PERMISSION_DELETE_COMMUNITIES,

    createEnabled = false,
    editEnabled = false,
    deleteEnabled = true,
    importEnabled = false,
    exportEnabled = false,

    adminMenuIcon = "inbox",
    adminMenuPriority = 4,

    searchSettings = calculateSearchSettings<TinderAnswerEntity>(false),
) {
}