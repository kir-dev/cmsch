package hu.bme.sch.cmsch.component.race

import hu.bme.sch.cmsch.config.OwnershipType
import hu.bme.sch.cmsch.config.StartupPropertyConfig
import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.model.UserEntity
import hu.bme.sch.cmsch.repository.GroupRepository
import hu.bme.sch.cmsch.repository.UserRepository
import hu.bme.sch.cmsch.repository.UserSelectorView
import hu.bme.sch.cmsch.service.*
import hu.bme.sch.cmsch.util.transaction
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/race")
@ConditionalOnBean(RaceComponent::class)
class RaceRecordController(
    repo: RaceRecordRepository,
    component: RaceComponent,
    private val groups: GroupRepository,
    private val users: UserRepository,
    private val raceCategories: RaceCategoryRepository,
    private val startupPropertyConfig: StartupPropertyConfig,
    private val clock: TimeService,
    services: EntityPageServices,
) : OneDeepEntityPage<RaceRecordEntity>(
    "race",
    RaceRecordEntity::class, ::RaceRecordEntity,
    "Eredmény", "Mérések",
    "Időmérő eredmények nyers időeredményei",

    services,
    repo,
    component,

    entitySourceMapping = mapOf(
        "RaceCategoryEntity" to {
            val results = mutableListOf<String>()
            results.add("")
            results.addAll(services.transactionManager.transaction(readOnly = true) { raceCategories.findAll() }
                .map { it.slug }
                .sorted()
                .toList())
            return@to results
        },
        "GroupEntity" to {
            val results = mutableListOf<String>()
            results.add("-")
            results.addAll(services.transactionManager.transaction(readOnly = true) { groups.findAllGroupNames() }
                .map { it.name }
                .sorted().toList())
            return@to results
        },
        "UserEntity" to {
            val results = mutableListOf<String>()
            results.add("-")
            results.addAll(services.transactionManager.transaction(readOnly = true) { users.findAllSelectorView() }
                .sortedBy { it.fullNameWithAlias }
                .map { mapUsername(it) }
                .toList())
            return@to results
        },
    ),

    showPermission =   StaffPermissions.PERMISSION_SHOW_RACE,
    createPermission = StaffPermissions.PERMISSION_CREATE_RACE,
    editPermission =   StaffPermissions.PERMISSION_EDIT_RACE,
    deletePermission = StaffPermissions.PERMISSION_DELETE_RACE,

    createEnabled = true,
    editEnabled   = true,
    deleteEnabled = true,

    adminMenuIcon = "timer",

    searchSettings = calculateSearchSettings<RaceRecordEntity>(false)
) {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun onEntityPreSave(entity: RaceRecordEntity, auth: Authentication): Boolean {
        if (entity.time <= 0f) {
            log.error("Invalid time: {} so rejected", entity.time)
            return false
        }
        return when (startupPropertyConfig.raceOwnershipMode) {
            OwnershipType.USER -> processUserSubmission(entity)
            OwnershipType.GROUP -> processGroupSubmission(entity)
        }
    }

    private fun processGroupSubmission(entity: RaceRecordEntity): Boolean {
        if (entity.groupName.isNotBlank()) {
            val groupEntity = transactionManager.transaction(readOnly = true) { groups.findByName(entity.groupName) }
            if (groupEntity.isPresent) {
                entity.groupId = groupEntity.orElseThrow().id
                entity.groupName = groupEntity.orElseThrow().name
                entity.userName = ""
                entity.userId = 0
                entity.timestamp = clock.getTimeInSeconds()
            } else {
                log.error("Group not found: {} so rejected", entity.userName)
                return false
            }
        }
        return true
    }

    private fun processUserSubmission(entity: RaceRecordEntity): Boolean {
        if (entity.userName.isNotBlank() && entity.userName != "-") {
            val id = entity.userName.split("|").getOrNull(1)?.trim()?.toIntOrNull() ?: 0
            val user = transactionManager.transaction(readOnly = true) { users.findById(id) }

            if (user.isPresent) {
                entity.userName = user.orElseThrow().fullName
                entity.userId = user.orElseThrow().id
                entity.groupId = user.orElseThrow().group?.id
                entity.groupName = user.orElseThrow().group?.name ?: ""
                entity.timestamp = clock.getTimeInSeconds()
            } else {
                log.error("User not found: {} so rejected", entity.userName)
                return false
            }
        }
        return true
    }

    override fun onPreEdit(actualEntity: RaceRecordEntity): RaceRecordEntity {
        val userId = actualEntity.userId ?: return actualEntity
        val copy = actualEntity.copy()
        val user = users.findById(userId).orElse(null) ?: return actualEntity
        copy.userName = mapUsername(user)
        return copy
    }

}


private fun mapUsername(it: UserEntity) =
    "${it.fullNameWithAlias} | ${it.id} | [${it.provider.firstOrNull() ?: 'n'}] ${it.email ?: ""}"

private fun mapUsername(it: UserSelectorView) =
    "${it.fullNameWithAlias} | ${it.id} | [${it.provider.firstOrNull() ?: 'n'}] ${it.email}"
