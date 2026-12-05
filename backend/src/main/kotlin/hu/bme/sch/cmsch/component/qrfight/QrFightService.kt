package hu.bme.sch.cmsch.component.qrfight

import tools.jackson.core.type.TypeReference
import tools.jackson.databind.ObjectMapper
import hu.bme.sch.cmsch.addon.indulasch.IndulaschIntegrationService
import hu.bme.sch.cmsch.addon.indulasch.IndulaschTextWidgetDto
import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.component.token.*
import hu.bme.sch.cmsch.component.token.TokenCollectorStatus.*
import hu.bme.sch.cmsch.config.OwnershipType
import hu.bme.sch.cmsch.config.StartupPropertyConfig
import hu.bme.sch.cmsch.model.UserEntity
import hu.bme.sch.cmsch.repository.GroupRepository
import hu.bme.sch.cmsch.repository.UserRepository
import hu.bme.sch.cmsch.service.TimeService
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.resilience.annotation.Retryable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.sql.SQLException
import java.util.*

const val TIMER_OCCURRENCE = 10

private const val NOBODY = "senki"

data class TowerHistoryEntry(
    val userName: String = NOBODY,
    val userId: Int = 0,
    val ownerGroup: String = NOBODY,
    val ownerGroupId: Int = 0,
    val timestamp: Long = 0
)

@Service
@ConditionalOnBean(QrFightComponent::class)
class QrFightService(
    private val qrTowerRepository: QrTowerRepository,
    private val qrLevelRepository: QrLevelRepository,
    private val userRepository: UserRepository,
    private val groupRepository: GroupRepository,
    private val tokenPropertyRepository: Optional<TokenPropertyRepository>,
    private val clock: TimeService,
    private val objectMapper: ObjectMapper,
    private val startupPropertyConfig: StartupPropertyConfig,
    private val indulaschIntegrationService: IndulaschIntegrationService,
    private val qrFightComponent: QrFightComponent
) {

    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional(readOnly = true)
    fun getLevelsForGroups(groupId: Int?, groupName: String): QrFightOverviewView {
        val levels = qrLevelRepository.findAllByVisibleTrueAndEnabledTrue()
            .sortedBy { it.order }

        return QrFightOverviewView(
            levels.filter { !it.extraLevel && !it.treasureHuntLevel }.map { mapLevel(it, groupId, groupName) },
            levels.filter { it.extraLevel }.map { mapLevel(it, groupId, groupName) },
            levels.filter { it.treasureHuntLevel && !it.extraLevel }.map { mapTreasureHunt(it, groupId, groupName) }
        )
    }

    private fun mapLevel(level: QrLevelEntity, groupId: Int?, groupName: String): QrFightLevelView {
        val outOfDate = !clock.inRange(level.availableFrom, level.availableTo, clock.getTimeInSeconds())
        val isOpen = groupId != null && isLevelOpenForGroup(level, groupId)
        val isCompleted = groupId != null && isLevelCompletedForGroup(level, groupId)

        val status = decideStatus(groupId, level, outOfDate, isOpen, isCompleted)

        val teams = tokenPropertyRepository.orElseThrow().findAllByToken_Type(level.category)
            .groupBy { it.ownerGroup?.name ?: "..." }
            .map { it.key to it.value.count() }
            .toMap()

        val allTowers = qrTowerRepository.findAllByCategory(level.category)
        val towers = allTowers.filter { !it.totem }.map {
            TowerView(
                it.displayName,
                if (groupId != null && groupId != 0 && groupId == it.ownerGroupId) it.ownerMessage else it.publicMessage,
                it.ownerGroupName,
                it.holder,
                it.holderFor
            )
        }
        val totems = allTowers.filter { it.totem }.map {
            TotemView(
                it.displayName,
                if (groupId != null && groupId != 0 && groupId == it.ownerGroupId) it.ownerMessage else it.publicMessage,
                it.ownerGroupName,
            )
        }

        val maxCollected = teams.maxOfOrNull { it.value } ?: 0
        return QrFightLevelView(
            name = level.displayName,
            description = when (status) {
                LevelStatus.OPEN -> level.hintWhileOpen
                LevelStatus.COMPLETED -> level.hintAfterCompleted
                else -> level.hintBeforeEnabled
            },
            tokenCount = teams[groupName] ?: 0,
            status = status,
            owners = teams.filterValues { it == maxCollected }.map { it.key }.joinToString(", "),
            teams = teams,
            towers = towers,
            totems = totems
        )
    }

    private fun mapTreasureHunt(level: QrLevelEntity, groupId: Int?, groupName: String): QrTreasureHuntLevelView {
        val outOfDate = !clock.inRange(level.availableFrom, level.availableTo, clock.getTimeInSeconds())
        val isOpen = groupId != null && isLevelOpenForGroup(level, groupId)
        val isCompleted = groupId != null && isLevelCompletedForGroup(level, groupId)

        val status = decideStatus(groupId, level, outOfDate, isOpen, isCompleted)

        val teams = tokenPropertyRepository.orElseThrow().findAllByToken_Type(level.category)
            .groupBy { it.ownerGroup?.name ?: "..." }
            .map { it.key to it.value.count() }
            .toMap()

        val maxCollected = teams.maxOfOrNull { it.value } ?: 0
        val foundTokens = tokenPropertyRepository.orElseThrow().findAllByOwnerGroup_IdAndToken_Type(groupId ?: -1, level.category)
            .map { it.token!!.displayDescription }
            .sorted()

        return QrTreasureHuntLevelView(
            name = level.displayName,
            description = when (status) {
                LevelStatus.OPEN -> level.hintWhileOpen
                LevelStatus.COMPLETED -> level.hintAfterCompleted
                else -> level.hintBeforeEnabled
            },
            tokenCount = teams[groupName] ?: 0,
            status = status,
            owners = teams.filterValues { it == maxCollected }.map { it.key }.joinToString(", "),
            teams = teams,
            foundTokens = foundTokens
        )
    }

    @Transactional(readOnly = true)
    fun getLevelsForUsers(user: CmschUser?): QrFightOverviewView {
        val levels = qrLevelRepository.findAllByVisibleTrueAndEnabledTrue()
            .sortedBy { it.order }

        return QrFightOverviewView(
            levels.filter { !it.extraLevel && !it.treasureHuntLevel }.map { mapLevel(it, user) },
            levels.filter { it.extraLevel }.map { mapLevel(it, user) },
            levels.filter { it.treasureHuntLevel && !it.extraLevel }.map { mapTreasureHunt(it, user) }
        )
    }

    private fun mapLevel(level: QrLevelEntity, user: CmschUser?): QrFightLevelView {
        val outOfDate = !clock.inRange(level.availableFrom, level.availableTo, clock.getTimeInSeconds())
        val isOpen = user != null && isLevelOpenForUser(level, user)
        val isCompleted = user != null && isLevelCompletedForUser(level, user)

        val status = decideStatus(user, level, outOfDate, isOpen, isCompleted)

        val teams = tokenPropertyRepository.orElseThrow().findAllByToken_Type(level.category)
            .groupBy { it.ownerUser?.id ?: -1 }
            .map { (it.value.firstOrNull()?.ownerUser?.fullName ?: "...") to it.value.count() }
            .toMap()

        val allTowers = qrTowerRepository.findAllByCategory(level.category)
        val towers = allTowers.filter { !it.totem }.map { t ->
            TowerView(
                t.displayName,
                if (user?.id == t.ownerUserId) t.ownerMessage else t.publicMessage,
                t.ownerUserName,
                userRepository.findById(t.holder.toIntOrNull() ?: 0).map { it.fullName }.orElse(null),
                t.holderFor
            )
        }
        val totems = allTowers.filter { it.totem }.map { t ->
            TotemView(
                t.displayName,
                if (user?.id == t.ownerUserId) t.ownerMessage else t.publicMessage,
                t.ownerUserName
            )
        }

        val maxCollected = teams.maxOfOrNull { it.value } ?: 0
        return QrFightLevelView(
            name = level.displayName,
            description = when (status) {
                LevelStatus.OPEN -> level.hintWhileOpen
                LevelStatus.COMPLETED -> level.hintAfterCompleted
                else -> level.hintBeforeEnabled
            },
            tokenCount = teams[user?.userName] ?: 0,
            status = status,
            owners = teams.filterValues { it == maxCollected }.map { it.key }.joinToString(", "),
            teams = teams,
            towers = towers,
            totems = totems
        )
    }

    private fun mapTreasureHunt(level: QrLevelEntity, user: CmschUser?): QrTreasureHuntLevelView {
        val outOfDate = !clock.inRange(level.availableFrom, level.availableTo, clock.getTimeInSeconds())
        val isOpen = user != null && isLevelOpenForUser(level, user)
        val isCompleted = user != null && isLevelCompletedForUser(level, user)

        val status = decideStatus(user, level, outOfDate, isOpen, isCompleted)

        val teams = tokenPropertyRepository.orElseThrow().findAllByToken_Type(level.category)
            .groupBy { it.ownerUser?.id ?: -1 }
            .map { (it.value.firstOrNull()?.ownerUser?.fullName ?: "...") to it.value.count() }
            .toMap()

        val maxCollected = teams.maxOfOrNull { it.value } ?: 0
        val foundTokens = tokenPropertyRepository.orElseThrow().findAllByOwnerUser_IdAndToken_Type(user?.id ?: -1, level.category)
            .map { it.token!!.displayDescription }
            .sorted()

        return QrTreasureHuntLevelView(
            name = level.displayName,
            description = when (status) {
                LevelStatus.OPEN -> level.hintWhileOpen
                LevelStatus.COMPLETED -> level.hintAfterCompleted
                else -> level.hintBeforeEnabled
            },
            tokenCount = teams[user?.userName] ?: 0,
            status = status,
            owners = teams.filterValues { it == maxCollected }.map { it.key }.joinToString(", "),
            teams = teams,
            foundTokens = foundTokens
        )
    }


    private fun decideStatus(
        entity: Any?,
        level: QrLevelEntity,
        outOfDate: Boolean,
        isOpen: Boolean,
        isCompleted: Boolean
    ) = if (entity == null) {
        LevelStatus.NOT_LOGGED_IN
    } else if (!level.enabled || outOfDate) {
        LevelStatus.NOT_ENABLED
    } else if (!isOpen) {
        LevelStatus.NOT_UNLOCKED
    } else if (isCompleted) {
        LevelStatus.COMPLETED
    } else {
        LevelStatus.OPEN
    }

    fun onTokenScanForGroup(user: CmschUser, groupId: Int, groupName: String, token: TokenEntity): TokenSubmittedView {
        if (tokenPropertyRepository.isEmpty)
            return TokenSubmittedView(QR_FIGHT_INTERNAL_ERROR, null, null, null)
        val repo = tokenPropertyRepository.orElseThrow()

        // Check Level INFO
        val levels = qrLevelRepository.findAllByCategory(token.type)
        if (levels.isNotEmpty()) {
            val level = levels.first()
            val outOfDate = !clock.inRange(level.availableFrom, level.availableTo, clock.getTimeInSeconds())
            if (!level.enabled || outOfDate) {
                log.info("Level '{}' out disabled:{} or out-of-date:{} for user '{}' group '{}'",
                    level.displayName, !level.enabled, outOfDate, user.userName, user.groupName)
                return TokenSubmittedView(QR_FIGHT_LEVEL_LOCKED, token.title, null, null)
            }
            if (!isLevelOpenForGroup(level, groupId)) {
                log.info("Level '{}' is not unlocked for user '{}' group '{}'",
                    level.displayName, user.userName, user.groupName)
                return TokenSubmittedView(QR_FIGHT_LEVEL_NOT_OPEN, token.title, null, null)
            }
        }

        // Check for TOWERS
        val action = token.action
        if (action.startsWith("capture:")) {
            return handleTowerCaptureForGroup(action, token, user, groupId, groupName)
        } else if (action.startsWith("history:")) {
            return handleTowerHistoryForGroup(action, token, user, groupId, groupName)
        } else if (action.startsWith("enslave:")) {
            return handleTowerEnslaveForGroup(action, token, user, groupId, groupName)
        }

        if (repo.findByToken_TokenAndOwnerGroup_Id(token.token, groupId).isPresent) {
            log.info("Token '{}' already collected by group:{} (user:{})", token.title, groupName, user.userName)
            return TokenSubmittedView(ALREADY_SCANNED, token.title, token.displayDescription, token.displayIconUrl)
        }

        val groupEntity = groupRepository.findById(groupId).orElseThrow()
        log.info("Token '{}' collected for user:{} group:{}", token.title, user.userName, groupName)
        repo.save(TokenPropertyEntity(0, null, groupEntity, token, clock.getTimeInSeconds()))
        return TokenSubmittedView(SCANNED, token.title, token.displayDescription, token.displayIconUrl)
    }

    private fun handleTowerCaptureForGroup(
        action: String,
        token: TokenEntity,
        user: CmschUser,
        groupId: Int,
        groupName: String
    ): TokenSubmittedView {
        val tower = action.split(":")[1]
        val towerEntity = qrTowerRepository.findAllBySelector(tower).firstOrNull()
            ?: return TokenSubmittedView(QR_FIGHT_TOWER_LOCKED, token.title, null, null)

        val outOfDate = !clock.inRange(towerEntity.availableFrom, towerEntity.availableTo, clock.getTimeInSeconds())
        if (towerEntity.locked || outOfDate) {
            log.info("Tower '{}' out locked:{} or out-of-date:{}", towerEntity.selector, towerEntity.locked, outOfDate)
            return TokenSubmittedView(getLockedStatus(towerEntity), token.title, null, null)
        }

        val dailyLimit = qrFightComponent.dailyTowerReadLimit
        if (dailyLimit != -1L){
            val history = towerEntity.history
                .split("\n")
                .filter { it.isNotBlank() } // Only non-empty lines
                // Skip lines that aren't valid entries (e.g. old CSV-style rows), they must not break captures
                .mapNotNull { runCatching { objectMapper.readValue(it, TowerHistoryEntry::class.java) }.getOrNull() }
                .filter { it.timestamp > clock.getTimeInSeconds() - 24 * 3600 }
                .filter { it.userId == user.id }

            if (history.size >= dailyLimit){
                log.info("Tower '{}' daily limit exceeded for user:{} (group:{})", towerEntity.selector, user.userName, groupName)
                return TokenSubmittedView(QR_TOWER_DAILY_LIMIT_EXCEEDED, token.title, null, null)
            }
        }

        if (towerEntity.totem && towerEntity.ownerGroupId != 0) {
            log.info("Totem '{}' already enslaved so group:{} (user:{}) cannot capture it", token.title, groupName, user.userName)
            return TokenSubmittedView(getCapturedStatus(towerEntity), token.title, null, null)
        }

        towerEntity.ownerGroupId = groupId
        towerEntity.ownerGroupName = groupName
        appendHistory(towerEntity, user.userName, user.id, groupName, groupId)
        qrTowerRepository.save(towerEntity)
        log.info("Tower '{}' captured by group:{} (user:{})", token.title, groupName, user.userName)
        return TokenSubmittedView(
            getCapturedStatus(towerEntity),
            token.title,
            token.displayDescription,
            token.displayIconUrl
        )
    }

    private fun handleTowerHistoryForGroup(
        action: String,
        token: TokenEntity,
        user: CmschUser,
        groupId: Int,
        groupName: String
    ): TokenSubmittedView {
        val tower = action.split(":")[1]
        val towerEntity = qrTowerRepository.findAllBySelector(tower).firstOrNull()
            ?: return TokenSubmittedView(QR_FIGHT_TOWER_LOCKED, token.title, null, null)

        val outOfDate = !clock.inRange(towerEntity.availableFrom, towerEntity.availableTo, clock.getTimeInSeconds())
        if (towerEntity.locked || outOfDate) {
            log.info(
                "Tower '{}' out locked:{} or out-of-date:{} for user '{}'",
                towerEntity.selector, towerEntity.locked, outOfDate, user.userName
            )
            return TokenSubmittedView(getLockedStatus(towerEntity), token.title, null, null)
        }

        appendHistory(towerEntity, user.userName, user.id, groupName, groupId)
        qrTowerRepository.save(towerEntity)
        log.info("Tower '{}' logged by group:{} (user:{})", token.title, groupName, user.userName)
        return TokenSubmittedView(
            getLoggedStatus(towerEntity),
            token.title,
            token.displayDescription,
            token.displayIconUrl
        )
    }

    private fun handleTowerEnslaveForGroup(
        action: String,
        token: TokenEntity,
        user: CmschUser,
        groupId: Int,
        groupName: String
    ): TokenSubmittedView {
        val tower = action.split(":")[1]
        val towerEntity = qrTowerRepository.findAllBySelector(tower).firstOrNull()
            ?: return TokenSubmittedView(QR_FIGHT_TOWER_LOCKED, token.title, null, null)

        val outOfDate = !clock.inRange(towerEntity.availableFrom, towerEntity.availableTo, clock.getTimeInSeconds())
        if (towerEntity.locked || outOfDate) {
            log.info(
                "Tower '{}' out locked:{} or out-of-date:{} for user '{}'",
                towerEntity.selector, towerEntity.locked, outOfDate, user.userName
            )
            return TokenSubmittedView(getLockedStatus(towerEntity), token.title, null, null)
        }

        if (towerEntity.ownerGroupId != 0) {
            log.info("Tower '{}' already enslaved so group:{} (user:{}) cannot capture it", token.title, groupName, user.userName)
            return TokenSubmittedView(QR_TOWER_ALREADY_ENSLAVED, token.title, null, token.displayIconUrl)
        }

        towerEntity.ownerGroupId = groupId
        towerEntity.ownerGroupName = groupName
        appendHistory(towerEntity, user.userName, user.id, groupName, groupId)
        qrTowerRepository.save(towerEntity)
        log.info("Tower '{}' enslaved by group:{} (user:{})", token.title, groupName, user.userName)
        return TokenSubmittedView(
            getEnslavedStatus(towerEntity),
            token.title,
            token.displayDescription,
            token.displayIconUrl
        )
    }

    private fun appendHistory(towerEntity: QrTowerEntity, userName: String, userId: Int, groupName: String, groupId: Int) {
        towerEntity.history += objectMapper.writeValueAsString(TowerHistoryEntry(
            userName = userName, userId = userId, ownerGroup = groupName, ownerGroupId = groupId,
            timestamp = clock.getTimeInSeconds()
        )) + "\n"
    }

    private fun getLockedStatus(towerEntity: QrTowerEntity): TokenCollectorStatus =
        if (towerEntity.totem) QR_FIGHT_TOTEM_LOCKED else QR_FIGHT_TOWER_LOCKED

    private fun getEnslavedStatus(towerEntity: QrTowerEntity): TokenCollectorStatus =
        if (towerEntity.totem) QR_TOTEM_ENSLAVED else QR_TOWER_ENSLAVED

    private fun getAlreadyEnslavedStatus(towerEntity: QrTowerEntity): TokenCollectorStatus =
        if (towerEntity.totem) QR_TOTEM_ALREADY_ENSLAVED else QR_TOWER_ALREADY_ENSLAVED

    private fun getLoggedStatus(towerEntity: QrTowerEntity): TokenCollectorStatus =
        if (towerEntity.totem) QR_TOTEM_LOGGED else QR_TOWER_LOGGED

    private fun getCapturedStatus(towerEntity: QrTowerEntity): TokenCollectorStatus =
        if (towerEntity.totem) QR_TOTEM_ENSLAVED else QR_TOWER_CAPTURED

    private fun isLevelOpenForGroup(level: QrLevelEntity, groupId: Int): Boolean {
        if (level.dependsOn.isBlank())
            return true
        val dependencyLevels = qrLevelRepository.findAllByCategory(level.dependsOn)
        if (dependencyLevels.isEmpty())
            return true
        val dependencyLevel = dependencyLevels.first()

        val completedTokens = tokenPropertyRepository.orElseThrow()
            .countAllByOwnerGroup_IdAndToken_TypeAndToken_ActiveTargetTrue(groupId, dependencyLevel.category)
        return completedTokens >= dependencyLevel.minAmountToComplete
    }

    private fun isLevelCompletedForGroup(level: QrLevelEntity, groupId: Int): Boolean {
        val completedTokens = tokenPropertyRepository.orElseThrow()
            .countAllByOwnerGroup_IdAndToken_TypeAndToken_ActiveTargetTrue(groupId, level.category)
        return completedTokens >= level.minAmountToComplete
    }

    fun onTokenScanForUser(user: UserEntity, token: TokenEntity): TokenSubmittedView {
        if (tokenPropertyRepository.isEmpty)
            return TokenSubmittedView(QR_FIGHT_INTERNAL_ERROR, null, null, null)
        val repo = tokenPropertyRepository.orElseThrow()

        // Check Level INFO
        val levels = qrLevelRepository.findAllByCategory(token.type)
        if (levels.isNotEmpty()) {
            val level = levels.first()
            val outOfDate = !clock.inRange(level.availableFrom, level.availableTo, clock.getTimeInSeconds())
            if (!level.enabled || outOfDate) {
                log.info("Level '{}' out disabled:{} or out-of-date:{} for user '{}'",
                    level.displayName, !level.enabled, outOfDate, user.fullName)
                return TokenSubmittedView(QR_FIGHT_LEVEL_LOCKED, token.title, null, null)
            }
            if (!isLevelOpenForUser(level, user)) {
                log.info("Level '{}' is not unlocked for user '{}'", level.displayName, user.fullName)
                return TokenSubmittedView(QR_FIGHT_LEVEL_LOCKED, token.title, null, null)
            }
            if (level.treasureHuntLevel && token.action.startsWith("treasure:")){
                val treasuresRequired = token.action.removePrefix("treasure:").trim().toIntOrNull()
                    ?: 0.also { log.warn("Treasure hunt token '{}' has an invalid action: '{}'", token.title, token.action) }
                val treasuresFound = repo.countAllByOwnerUser_IdAndToken_Type(user.id, token.type)
                if (treasuresFound < treasuresRequired){
                    log.info("Treasure hunt token '{}' requires {} treasures but user '{}' has only found {}", token.title, treasuresRequired, user.fullName, treasuresFound)
                    return TokenSubmittedView(QR_TREASURE_NOT_AVAILABLE, token.title, null, null)
                }
            }
        }

        // Check for TOWERS
        val action = token.action
        if (action.startsWith("capture:")) {
            return handleTowerCaptureForUser(action, token, user)
        } else if (action.startsWith("history:")) {
            return handleTowerHistoryForUser(action, token, user)
        } else if (action.startsWith("enslave:")) {
            return handleTowerEnslaveForUser(action, token, user)
        }

        if (repo.findByToken_TokenAndOwnerUser_Id(token.token, user.id).isPresent) {
            log.info("Token '{}' already collected by user:{}", token.title, user.fullName)
            return TokenSubmittedView(ALREADY_SCANNED, token.title, token.displayDescription, token.displayIconUrl)
        }

        log.info("Token '{}' collected for user:{}", token.title, user.fullName)
        repo.save(TokenPropertyEntity(0, user, null, token, clock.getTimeInSeconds()))
        return TokenSubmittedView(SCANNED, token.title, token.displayDescription, token.displayIconUrl)
    }

    private fun handleTowerCaptureForUser(
        action: String,
        token: TokenEntity,
        user: UserEntity
    ): TokenSubmittedView {
        val tower = action.split(":")[1]
        val towerEntity = qrTowerRepository.findAllBySelector(tower).firstOrNull()
            ?: return TokenSubmittedView(QR_FIGHT_TOWER_LOCKED, token.title, token.displayDescription, token.displayIconUrl)

        val outOfDate = !clock.inRange(towerEntity.availableFrom, towerEntity.availableTo, clock.getTimeInSeconds())
        if (towerEntity.locked || outOfDate) {
            log.info("Tower '{}' out locked:{} or out-of-date:{}", towerEntity.selector, towerEntity.locked, outOfDate)
            return TokenSubmittedView(
                getLockedStatus(towerEntity),
                token.title,
                token.displayDescription,
                token.displayIconUrl
            )
        }

        if (towerEntity.totem && towerEntity.ownerUserId != 0) {
            log.info("Totem '{}' already enslaved so user:{} cannot capture it", token.title, user.userName)
            return TokenSubmittedView(getCapturedStatus(towerEntity), token.title, null, null)
        }

        towerEntity.ownerUserId = user.id
        towerEntity.ownerUserName = user.fullNameWithAlias
        appendHistory(towerEntity, user.fullNameWithAlias, user.id, "n/a", 0)

        qrTowerRepository.save(towerEntity)
        log.info("Tower '{}' captured by user:{}", token.title, user.fullName)
        return TokenSubmittedView(
            getCapturedStatus(towerEntity),
            token.title,
            token.displayDescription,
            token.displayIconUrl
        )
    }

    private fun handleTowerHistoryForUser(
        action: String,
        token: TokenEntity,
        user: UserEntity
    ): TokenSubmittedView {
        val tower = action.split(":")[1]
        val towerEntity = qrTowerRepository.findAllBySelector(tower).firstOrNull()
            ?: return TokenSubmittedView(QR_FIGHT_TOWER_LOCKED, token.title, null, null)

        val outOfDate = !clock.inRange(towerEntity.availableFrom, towerEntity.availableTo, clock.getTimeInSeconds())
        if (towerEntity.locked || outOfDate) {
            log.info(
                "Tower '{}' out locked:{} or out-of-date:{} for user '{}'",
                towerEntity.selector, towerEntity.locked, outOfDate, user.fullName
            )
            return TokenSubmittedView(getLockedStatus(towerEntity), token.title, null, null)
        }

        appendHistory(towerEntity, user.fullNameWithAlias, user.id, "n/a", 0)
        qrTowerRepository.save(towerEntity)
        log.info("Tower '{}' logged by user:{}", token.title, user.fullName)
        return TokenSubmittedView(
            getLoggedStatus(towerEntity),
            token.title,
            token.displayDescription,
            token.displayIconUrl
        )
    }

    private fun handleTowerEnslaveForUser(
        action: String,
        token: TokenEntity,
        user: UserEntity
    ): TokenSubmittedView {
        val tower = action.split(":")[1]
        val towerEntity = qrTowerRepository.findAllBySelector(tower).firstOrNull()
            ?: return TokenSubmittedView(QR_FIGHT_TOWER_LOCKED, token.title, null, null)

        val outOfDate = !clock.inRange(towerEntity.availableFrom, towerEntity.availableTo, clock.getTimeInSeconds())
        if (towerEntity.locked || outOfDate) {
            log.info(
                "Tower '{}' out locked:{} or out-of-date:{} for user '{}'",
                towerEntity.selector, towerEntity.locked, outOfDate, user.fullName
            )
            return TokenSubmittedView(getLockedStatus(towerEntity), token.title, null, null)
        }

        if (towerEntity.ownerUserId != 0) {
            log.info("Tower '{}' already enslaved so (user:{}) cannot capture it", token.title, user.fullName)
            return TokenSubmittedView(getAlreadyEnslavedStatus(towerEntity), token.title, null, token.displayIconUrl)
        }

        towerEntity.ownerUserId = user.id
        towerEntity.ownerUserName = user.fullNameWithAlias
        appendHistory(towerEntity, user.fullNameWithAlias, user.id, "n/a", 0)
        qrTowerRepository.save(towerEntity)
        log.info("Tower '{}' enslaved by user:{}", token.title, user.fullName)
        return TokenSubmittedView(
            getEnslavedStatus(towerEntity),
            token.title,
            token.displayDescription,
            token.displayIconUrl
        )
    }

    private fun isLevelOpenForUser(level: QrLevelEntity, user: CmschUser): Boolean {
        if (level.dependsOn.isBlank())
            return true
        val dependencyLevels = qrLevelRepository.findAllByCategory(level.dependsOn)
        if (dependencyLevels.isEmpty())
            return true
        val dependencyLevel = dependencyLevels.first()

        val completedTokens = tokenPropertyRepository.orElseThrow()
            .countAllByOwnerUser_IdAndToken_TypeAndToken_ActiveTargetTrue(user.id, dependencyLevel.category)
        return completedTokens >= dependencyLevel.minAmountToComplete
    }

    private fun isLevelCompletedForUser(level: QrLevelEntity, user: CmschUser): Boolean {
        val completedTokens = tokenPropertyRepository.orElseThrow()
            .countAllByOwnerUser_IdAndToken_TypeAndToken_ActiveTargetTrue(user.id, level.category)
        return completedTokens >= level.minAmountToComplete
    }

    @Retryable(value = [ SQLException::class ], maxRetries = 5, delay = 500L, multiplier = 1.5)
    @Transactional(readOnly = false, isolation = Isolation.SERIALIZABLE)
    fun executeTowerTimer() {
        log.info("Tower time!")
        val now = clock.getTimeInSeconds()
        val towers = qrTowerRepository.findAllByRecordTimeTrue()
            .filter { !it.totem && !it.locked && clock.inRange(it.availableFrom, it.availableTo, now) }

        when (startupPropertyConfig.tokenOwnershipMode) {
            OwnershipType.USER -> {
                val updated = towers.map { tower ->
                    val state = mutableMapOf<String, Int>()
                    if (tower.state.isNotBlank())
                        state.putAll(parseState(tower.state))
                    // Time while nobody owns the tower isn't credited to anyone
                    if (tower.ownerUserId != 0)
                        state[tower.ownerUserId.toString()] = (state[tower.ownerUserId.toString()] ?: 0) + 1
                    tower.state = serializeState(state)
                    val holders = state.filter { it.key.isNotBlank() && it.key != "0" }
                    tower.holder = holders.maxByOrNull { it.value }?.key ?: "0"
                    tower.holderFor = (holders.maxOfOrNull { it.value } ?: 0) * TIMER_OCCURRENCE
                    tower
                }.toMutableList()
                qrTowerRepository.saveAll(updated)
                log.info("Tower for USER timer executed, and updated {}/{} towers", updated.size, towers.size)
            }
            OwnershipType.GROUP -> {
                val updated = towers.map { tower ->
                    val state = mutableMapOf<String, Int>()
                    if (tower.state.isNotBlank())
                        state.putAll(parseState(tower.state))
                    // Time while nobody owns the tower isn't credited to anyone
                    if (tower.ownerGroupName.isNotBlank())
                        state[tower.ownerGroupName] = (state[tower.ownerGroupName] ?: 0) + 1
                    tower.state = serializeState(state)
                    tower.holder = state.entries.filter { it.key.isNotBlank() }.maxByOrNull { it.value }?.key ?: ""
                    tower.holderFor = (state.filter { it.key.isNotBlank() }.maxOfOrNull { it.value } ?: 0) * TIMER_OCCURRENCE
                    tower
                }.toMutableList()
                qrTowerRepository.saveAll(updated)
                log.info("Tower for GROUP timer executed, and updated {}/{} towers", updated.size, towers.size)
            }
        }
        setIndulaschText()
    }

    private fun serializeState(state: MutableMap<String, Int>): String {
        return objectMapper.writeValueAsString(state)
    }

    private fun parseState(state: String): MutableMap<String, Int> {
        return objectMapper.readValue(state, object : TypeReference<MutableMap<String, Int>>() {})
    }

    @Transactional(readOnly = true)
    fun getTowerDetails(selector: String): QrFightTowerDto {
        val tower = qrTowerRepository.findAllBySelector(selector).firstOrNull()
            ?: return QrFightTowerDto("TOWER NOT FOUND")
        return when (startupPropertyConfig.tokenOwnershipMode) {
            OwnershipType.GROUP -> QrFightTowerDto(
                tower.displayName,
                tower.ownerGroupName,
                tower.holder,
                tower.holderFor,
                tower.totem
            )
            OwnershipType.USER -> QrFightTowerDto(
                tower.displayName,
                tower.ownerUserName,
                userRepository.findById(tower.holder.toIntOrNull() ?: 0).map { it.fullNameWithAlias }.orElse(""),
                tower.holderFor,
                totem = tower.totem
            )
        }
    }

    fun setIndulaschText() {
        if (!qrFightComponent.indulaschTowerEnabled)
            return

        val tower = qrTowerRepository.findAllBySelector(qrFightComponent.indulaschTowerSelector)
            .firstOrNull()
            ?: return

        val (holderName, ownerName, holderIsOwner) = when (startupPropertyConfig.tokenOwnershipMode) {
            OwnershipType.GROUP -> Triple(
                tower.holder,
                tower.ownerGroupName,
                tower.holder.isNotBlank() && tower.holder == tower.ownerGroupName
            )
            OwnershipType.USER -> Triple(
                userRepository.findById(tower.holder.toIntOrNull() ?: 0).map { it.fullNameWithAlias }.orElse(""),
                tower.ownerUserName,
                tower.ownerUserId != 0 && tower.holder == tower.ownerUserId.toString()
            )
        }
        indulaschIntegrationService.setTextOnWidget(
            IndulaschTextWidgetDto(
                holderName.ifBlank { NOBODY },
                if (holderIsOwner) "Birtokló is" else "Birtokos: " + ownerName.ifBlank { NOBODY }
            )
        )
    }

    @Transactional(readOnly = true)
    fun getQrCountForGroup(groupId: Int): Int {
        return tokenPropertyRepository.map { it.countAllByOwnerGroup_Id(groupId) }.orElse(0)
    }

    @Transactional(readOnly = true)
    fun getTowerCountForGroup(groupId: Int): Int {
        return qrTowerRepository.countAllByOwnerGroupId(groupId)
    }

}
