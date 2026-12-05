package hu.bme.sch.cmsch.component.leaderboard

import hu.bme.sch.cmsch.component.challenge.ChallengeSubmissionRepository
import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.component.riddle.RiddleComponent
import hu.bme.sch.cmsch.component.riddle.RiddleEntityRepository
import hu.bme.sch.cmsch.component.riddle.RiddleMappingRepository
import hu.bme.sch.cmsch.component.task.SubmittedTaskRepository
import hu.bme.sch.cmsch.component.task.TaskComponent
import hu.bme.sch.cmsch.component.token.TokenComponent
import hu.bme.sch.cmsch.component.token.TokenPropertyRepository
import hu.bme.sch.cmsch.config.OwnershipType
import hu.bme.sch.cmsch.config.StartupPropertyConfig
import hu.bme.sch.cmsch.model.GroupEntity
import hu.bme.sch.cmsch.repository.GroupRepository
import hu.bme.sch.cmsch.repository.UserRepository
import hu.bme.sch.cmsch.util.CombinedKey
import jakarta.annotation.PostConstruct
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.resilience.annotation.Retryable
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.sql.SQLException
import java.util.*
import kotlin.collections.listOf

@Suppress("RedundantModalityModifier") // Spring transactional proxy requires it not to be final
@Service
@ConditionalOnBean(LeaderBoardComponent::class)
open class LeaderBoardService(
    private val groups: GroupRepository,
    private val users: UserRepository,
    private val leaderBoardComponent: LeaderBoardComponent,
    private val startupPropertyConfig: StartupPropertyConfig,
    private val taskSubmissions: Optional<SubmittedTaskRepository>,
    private val riddleSubmissions: Optional<RiddleMappingRepository>,
    private val riddleRepository: Optional<RiddleEntityRepository>,
    private val riddleComponent: Optional<RiddleComponent>,
    private val challengeSubmissions: Optional<ChallengeSubmissionRepository>,
    private val tokenSubmissions: Optional<TokenPropertyRepository>,
    private val taskComponent: Optional<TaskComponent>,
    private val tokenComponent: Optional<TokenComponent>
) {

    class TopListDetails(
        var id: Int,
        var name: String,
        var items: MutableMap<String, Int> = mutableMapOf(),
        var tokenRarities: Map<String, Int> = mapOf()
    ) {
        val total: Int
            get() = items.values.sumOf { it }
    }

    class TopListByCategoryDetails(
        var name: String,
        var items: Map<String, Int> = mapOf()
    )

    private val log = LoggerFactory.getLogger(javaClass)
    private var cachedTopListForGroups: List<LeaderBoardAsGroupEntryDto> = listOf()
    private var cachedTopListForUsers: List<LeaderBoardAsUserEntryDto> = listOf()
    private var cachedDetailsForGroups: List<TopListDetails> = listOf()
    private var cachedDetailsForUsers: List<TopListDetails> = listOf()

    @PostConstruct
    fun init() {
        // A failing recalculation must not prevent the application from starting
        try {
            recalculate()
        } catch (e: Exception) {
            log.error("Failed to calculate the leaderboard on startup", e)
        }
    }

    fun getBoardForGroups(): List<LeaderBoardAsGroupEntryDto> {
        if (leaderBoardComponent.leaderboardEnabled)
            return cachedTopListForGroups
        return listOf()
    }

    fun getBoardForUsers(): List<LeaderBoardAsUserEntryDto> {
        if (leaderBoardComponent.leaderboardEnabled)
            return cachedTopListForUsers
        return listOf()
    }

    fun getBoardDetailsForGroups(): List<TopListDetails> {
        if (leaderBoardComponent.leaderboardDetailsEnabled)
            return cachedDetailsForGroups
        return listOf()
    }

    fun getBoardDetailsForUsers(): List<TopListDetails> {
        if (leaderBoardComponent.leaderboardDetailsEnabled)
            return cachedDetailsForUsers
        return listOf()
    }

    fun getBoardDetailsByCategoryForGroups(
        filter: (List<TopListDetails>) -> List<TopListDetails> = { it }
    ): List<TopListByCategoryDetails> {
        if (leaderBoardComponent.leaderboardDetailsByCategoryEnabled)
            return transpose(filter(cachedDetailsForGroups))
        return listOf()
    }

    private fun transpose(cachedDetailsForGroups: List<TopListDetails>): List<TopListByCategoryDetails> {
        return cachedDetailsForGroups
            .flatMap { record -> record.items.entries.map { Triple(it.key, record.name, it.value) } }
            .groupBy { it.first }
            .map { category -> TopListByCategoryDetails(category.key, category.value.associate { it.second to it.third }) }
            .sortedBy { it.name }
    }

    fun getBoardDetailsByCategoryForUsers(
        filter: (List<TopListDetails>) -> List<TopListDetails> = { it }
    ): List<TopListByCategoryDetails> {
        if (leaderBoardComponent.leaderboardDetailsByCategoryEnabled)
            return transpose(filter(cachedDetailsForUsers))
        return listOf()
    }

    fun getBoardAnywaysForGroups(): List<LeaderBoardAsGroupEntryDto> {
        return cachedTopListForGroups
    }

    fun getBoardAnywaysForUsers(): List<LeaderBoardAsUserEntryDto> {
        return cachedTopListForUsers
    }

    fun getScoreOfGroup(groupName: String): Int? {
        if (leaderBoardComponent.leaderboardEnabled)
            return cachedTopListForGroups.find { it.name == groupName }?.totalScore ?: 0
        return null
    }

    fun getScoreOfUser(user: CmschUser): Int? {
        if (leaderBoardComponent.leaderboardEnabled)
            return cachedTopListForUsers.find { it.id == user.id }?.totalScore ?: 0
        return null
    }

    @Retryable(value = [ SQLException::class ], maxRetries = 5, delay = 500L, multiplier = 1.5)
    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    @Scheduled(fixedRate = 1000L * 60 * 10)
    open fun recalculate() {
        if (leaderBoardComponent.leaderboardFrozen) {
            log.info("Recalculating is disabled now")
            return
        }
        forceRecalculateForUsers()
        forceRecalculateForGroups()
    }

    @Retryable(value = [ SQLException::class ], maxRetries = 5, delay = 500L, multiplier = 1.5)
    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    open fun forceRecalculateForGroups() {
        val userIdToGroup by lazy{ users.findAll().associate { it.id to it.group } }
        val groupsById by lazy { groups.findAll().associateBy { it.id } }
        // Rows store the group name at submission time, which goes stale when a group is renamed: prefer the id
        fun resolveGroup(groupId: Int?, groupName: String): GroupEntity? =
            groupId?.let { groupsById[it] } ?: groups.findByName(groupName).orElse(null)

        val hintPercentage: Float = riddleComponent.map { it.hintScorePercent }.orElse(0) / 100f
        val details = mutableMapOf<Int, TopListDetails>()
        log.info("Recalculating group top list cache; hint:{}", hintPercentage)

        val tasksPercent = leaderBoardComponent.tasksPercent / 100.0f
        val tasks = when (startupPropertyConfig.taskOwnershipMode) {
            OwnershipType.GROUP -> {
                taskSubmissions.map { it.findAll() }.orElse(mutableListOf())
                    .groupBy { resolveGroup(it.groupId, it.groupName) }
                    .filter { it.key?.races ?: false }
                    .map {
                        LeaderBoardAsGroupEntryDto(
                            it.key!!.id,
                            it.key!!.name,
                            taskScore = (it.value.sumOf { s -> s.score } * tasksPercent).toInt())
                    }
            }
            OwnershipType.USER -> {
                if (leaderBoardComponent.addUserScoresForGroupScore) {
                    taskSubmissions.map { it.findAll() }.orElse(mutableListOf())
                        .groupBy { userIdToGroup[it.userId ?: 0] }
                        .filter { it.key?.races?:false }
                        .map {
                            LeaderBoardAsGroupEntryDto(
                                it.key!!.id,
                                it.key!!.name,
                                taskScore = (it.value.sumOf { s -> s.score } * tasksPercent).toInt())
                        }
                } else {
                    listOf()
                }
            }
        }
        val tasksTitle = taskComponent.map { it.menuDisplayName }.orElse("")
        tasks.forEach { task ->
            details.computeIfAbsent(task.id) { key -> TopListDetails(key, task.name) }
                .items.compute(tasksTitle) { _, value -> (value ?: 0) + task.taskScore }
        }

        val riddlesPercent = leaderBoardComponent.riddlesPercent / 100.0f
        val riddleCache = riddleRepository.map { repo -> repo.findAll().associateBy { it.id } }.orElse(mapOf())
        val riddles = when (startupPropertyConfig.riddleOwnershipMode) {
            OwnershipType.GROUP -> {
                riddleSubmissions.map { it.findAll() }.orElse(mutableListOf())
                    .groupBy { groups.findById(it.ownerGroupId).orElse(null) }
                    .filter { it.key?.races ?: false }
                    .map { riddleGroup ->
                        LeaderBoardAsGroupEntryDto(
                            riddleGroup.key?.id ?: 0,
                            riddleGroup.key?.name ?: "n/a",
                            riddleScore = (riddleGroup.value
                                .filter { it.completed && !it.skipped }
                                .sumOf { s ->
                                    ((riddleCache[s.riddleId]?.score?.toFloat() ?: 0f) * (if (s.hintUsed) hintPercentage else 1f)).toInt()
                                } * riddlesPercent).toInt())
                    }
            }
            OwnershipType.USER -> {
                if (leaderBoardComponent.addUserScoresForGroupScore) {
                    riddleSubmissions.map { it.findAll() }.orElse(mutableListOf())
                        .groupBy { userIdToGroup[it.ownerUserId] }
                        .filter { it.key?.races ?: false }
                        .map { riddleGroup ->
                            LeaderBoardAsGroupEntryDto(
                                riddleGroup.key?.id ?: 0,
                                riddleGroup.key?.name ?: "n/a",
                                riddleScore = (riddleGroup.value
                                    .filter { it.completed && !it.skipped }
                                    .sumOf { s ->
                                        ((riddleCache[s.riddleId]?.score?.toFloat() ?: 0f) * (if (s.hintUsed) hintPercentage else 1f)).toInt()
                                    } * riddlesPercent).toInt()
                            )
                        }
                } else {
                    listOf()
                }
            }
        }
        val riddleTitle = riddleComponent.map { it.menuDisplayName }.orElse("")
        riddles.forEach { riddle ->
            details.computeIfAbsent(riddle.id) { key -> TopListDetails(key, riddle.name) }
                .items.compute(riddleTitle) { _, value -> (value ?: 0) + riddle.riddleScore }
        }

        val challengesPercent = leaderBoardComponent.challengesPercent / 100.0f
        val challenges = when (startupPropertyConfig.challengeOwnershipMode) {
            OwnershipType.GROUP -> {
                challengeSubmissions.map { it.findAll() }.orElse(mutableListOf())
                    .groupBy { resolveGroup(it.groupId, it.groupName) }
                    .filter { it.key?.races ?: false }
                    .map { entity ->
                        entity.value.forEach { challenge ->
                            details.computeIfAbsent(entity.key!!.id) {
                                key -> TopListDetails(key, entity.key!!.name)
                            }.items.compute(challenge.category) {
                                _, value -> (value ?: 0) + (challenge.score * challengesPercent).toInt()
                            }
                        }
                        LeaderBoardAsGroupEntryDto(
                            entity.key!!.id,
                            entity.key!!.name,
                            challengeScore = entity.value.sumOf { s -> (s.score * challengesPercent).toInt() })
                    }
            }
            OwnershipType.USER -> {
                if (leaderBoardComponent.addUserScoresForGroupScore) {
                    challengeSubmissions.map { it.findAll() }.orElse(mutableListOf())
                        .groupBy { userIdToGroup[it.userId ?: 0] }
                        .filter { it.key?.races ?: false }
                        .map { entity ->
                            entity.value.forEach { challenge ->
                                details.computeIfAbsent(entity.key!!.id) {
                                    key -> TopListDetails(key, entity.value[0].groupName)
                                }.items.compute(challenge.category) {
                                    _, value -> (value ?: 0) + (challenge.score * challengesPercent).toInt()
                                }
                            }
                            LeaderBoardAsGroupEntryDto(
                                entity.key!!.id,
                                entity.key!!.name,
                                challengeScore = entity.value.sumOf { s -> (s.score * challengesPercent).toInt() }
                            )
                        }
                } else {
                    listOf()
                }
            }
        }

        val tokenPercent = leaderBoardComponent.tokenPercent / 100.0f
        val tokenTitle = tokenComponent.map { it.menuDisplayName }.orElse("")
        val pointsFromTokens = when (startupPropertyConfig.tokenOwnershipMode) {
            OwnershipType.USER -> {
                if (leaderBoardComponent.addUserScoresForGroupScore) {
                    tokenSubmissions.map { it.findAll() }.orElse(mutableListOf())
                        .groupBy { userIdToGroup[it.ownerUser?.id ?: 0] }
                        .filter { it.key?.races ?: false }
                        .map { (group, tokens) ->
                            val groupId = group?.id ?: 0
                            val groupName = group?.name ?: "n/a"
                            val tokenScore = (tokens.sumOf { s -> s.token?.score ?: 0 } * tokenPercent).toInt()

                            val groupDetails = details.computeIfAbsent(groupId) { TopListDetails(groupId, groupName) }
                            groupDetails.items.compute(tokenTitle) { _, value -> (value ?: 0) + tokenScore }

                            if (leaderBoardComponent.showTokenCountByRarity)
                                groupDetails.tokenRarities = tokens
                                    .groupBy { it.token?.rarity }
                                    .mapNotNull { (rarity, tokens) ->
                                        if (rarity.isNullOrBlank()) null
                                        else (rarity to tokens.size)
                                    }.toMap()

                            LeaderBoardAsGroupEntryDto(
                                groupId,
                                groupName,
                                tokenScore = tokenScore
                            )
                        }
                } else {
                    listOf()
                }
            }
            OwnershipType.GROUP -> {
                tokenSubmissions.map { submissions ->
                    submissions
                        .findAll()
                        .groupBy { it.ownerGroup }
                        .filter { it.key?.races ?: false }
                        .map { (group, tokens) ->
                            val groupId = group?.id ?: 0
                            val groupName = group?.name ?: "n/a"
                            val tokenScore = (tokens.sumOf { s -> s.token?.score ?: 0 } * tokenPercent).toInt()

                            val groupDetails = details.computeIfAbsent(groupId) { TopListDetails(groupId, groupName) }
                            groupDetails.items.compute(tokenTitle) { _, value -> (value ?: 0) + tokenScore }

                            if (leaderBoardComponent.showTokenCountByRarity)
                                groupDetails.tokenRarities = tokens
                                    .groupBy { it.token?.rarity }
                                    .mapNotNull { (rarity, tokens) ->
                                        if (rarity.isNullOrBlank()) null
                                        else (rarity to tokens.size)
                                    }.toMap()

                            LeaderBoardAsGroupEntryDto(
                                groupId,
                                groupName,
                                tokenScore = tokenScore
                            )
                        }
                }.orElse(mutableListOf())
            }
        }

        cachedTopListForGroups = sequenceOf(tasks, riddles, challenges, pointsFromTokens)
            .flatMap { it }
            .groupBy { CombinedKey(it.id, it.name) }
            .map { entries ->
                val taskScore = entries.value.sumOf { it.taskScore }
                val riddleScore = entries.value.sumOf { it.riddleScore }
                val challengeScore = entries.value.sumOf { it.challengeScore }
                val tokenScore = entries.value.sumOf { it.tokenScore }
                LeaderBoardAsGroupEntryDto(entries.key.id,
                    entries.key.name,
                    taskScore = taskScore,
                    riddleScore = riddleScore,
                    challengeScore = challengeScore,
                    tokenScore = tokenScore,
                    totalScore = taskScore + riddleScore + challengeScore + tokenScore)
            }
            .sortedByDescending { it.totalScore }

        details.forEach { it.value.items.entries.removeAll { (k, v) -> k.isBlank() || v == 0 } }
        cachedDetailsForGroups = details.values.sortedByDescending { it.total }
        log.info("Recalculating finished")
    }

    @Retryable(value = [ SQLException::class ], maxRetries = 5, delay = 500L, multiplier = 1.5)
    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    open fun forceRecalculateForUsers() {
        val hintPercentage: Float = riddleComponent.map { it.hintScorePercent }.orElse(0) / 100f
        log.info("Recalculating user top list cache; hint:{}", hintPercentage)
        val details = mutableMapOf<Int, TopListDetails>()

        val tasksPercent = leaderBoardComponent.tasksPercent / 100.0f
        val tasks = when (startupPropertyConfig.taskOwnershipMode) {
            OwnershipType.GROUP -> listOf()
            OwnershipType.USER -> {
                taskSubmissions.map { it.findAll() }.orElse(mutableListOf())
                    .groupBy { it.userId }
                    .map { entity ->
                        val user = users.findById(entity.key ?: 0)
                        LeaderBoardAsUserEntryDto(
                            entity.key ?: 0,
                            user.map { it.fullName }.orElse("n/a"),
                            user.map { it.groupName }.orElse("-"),
                            taskScore = (entity.value.sumOf { s -> s.score } * tasksPercent).toInt()
                        )
                    }
            }
        }
        val tasksTitle = taskComponent.map { it.menuDisplayName }.orElse("")
        tasks.forEach {
            details.computeIfAbsent(it.id) { key -> TopListDetails(key, it.name) }
                .items.compute(tasksTitle) { _, value -> (value ?: 0) + it.taskScore }
        }

        val riddlesPercent = leaderBoardComponent.riddlesPercent / 100.0f
        val riddleCache = riddleRepository.map { repo -> repo.findAll().associateBy { it.id } }.orElse(mapOf())
        val riddles = when (startupPropertyConfig.riddleOwnershipMode) {
            OwnershipType.GROUP -> listOf()
            OwnershipType.USER -> {
                riddleSubmissions.map { it.findAll() }.orElse(mutableListOf())
                    .groupBy { users.findById(it.ownerUserId).orElse(null) }
                    .filterKeys { it != null }
                    .map { riddleGroup ->
                        LeaderBoardAsUserEntryDto(riddleGroup.key?.id ?: 0,
                            riddleGroup.key?.fullName ?: "n/a",
                            riddleGroup.key?.groupName ?: "-",
                            riddleScore = (riddleGroup.value
                                .filter { it.completed && !it.skipped }
                                .sumOf { s ->
                                    ((riddleCache[s.riddleId]?.score?.toFloat() ?: 0f) * (if (s.hintUsed) hintPercentage else 1f)).toInt()
                                } * riddlesPercent).toInt()
                        )
                    }
            }
        }
        val riddleTitle = riddleComponent.map { it.menuDisplayName }.orElse("")
        riddles.forEach {
            details.computeIfAbsent(it.id) { key -> TopListDetails(key, it.name) }
                .items.compute(riddleTitle) { _, value -> (value ?: 0) + it.riddleScore }
        }

        val challengesPercent = leaderBoardComponent.challengesPercent / 100.0f
        val challenges = when (startupPropertyConfig.challengeOwnershipMode) {
            OwnershipType.GROUP -> listOf()
            OwnershipType.USER -> {
                challengeSubmissions.map { it.findAll() }.orElse(mutableListOf())
                    .filter { it.userId != null } // entries saved without a user don't belong on the user board
                    .groupBy { it.userId }
                    .map { entity ->
                        entity.value.forEach { challenge ->
                            details.computeIfAbsent(entity.key ?: 0) { key ->
                                TopListDetails(
                                    key,
                                    entity.value[0].userName
                                )
                            }.items.compute(challenge.category) {
                                _, value -> (value ?: 0) + (challenge.score * challengesPercent).toInt()
                            }
                        }
                        LeaderBoardAsUserEntryDto(
                            entity.key ?: 0,
                            entity.value[0].userName,
                            entity.value[0].groupName,
                            challengeScore = entity.value.sumOf { s -> (s.score * challengesPercent).toInt() }
                        )
                    }
            }
        }

        val tokenPercent = leaderBoardComponent.tokenPercent / 100.0f
        val tokens = when (startupPropertyConfig.tokenOwnershipMode) {
            OwnershipType.GROUP -> listOf()
            OwnershipType.USER -> {
                tokenSubmissions.map { it.findAll() }.orElse(mutableListOf())
                    .groupBy { it.ownerUser?.id ?: 0 }
                    .map { entity ->
                        LeaderBoardAsUserEntryDto(
                            entity.key,
                            entity.value[0].ownerUser?.fullName ?: "n/a",
                            entity.value[0].ownerUser?.groupName ?: entity.value[0].ownerGroup?.name ?: "n/a",
                            tokenScore = (entity.value.sumOf { s -> s.token?.score ?: 0 } * tokenPercent).toInt()
                        )
                    }
            }
        }
        val tokenTitle = tokenComponent.map { it.menuDisplayName }.orElse("")
        tokens.forEach {
            details.computeIfAbsent(it.id) { key -> TopListDetails(key, it.name) }
                .items.compute(tokenTitle) { _, value -> (value ?: 0) + it.tokenScore }
        }

        cachedTopListForUsers = sequenceOf(tasks, riddles, challenges, tokens)
            .flatMap { it }
            .groupBy { it.id }
            .map { entries ->
                val taskScore = entries.value.sumOf { it.taskScore }
                val riddleScore = entries.value.sumOf { it.riddleScore }
                val challengeScore = entries.value.sumOf { it.challengeScore }
                val tokenScore = entries.value.sumOf { it.tokenScore }
                LeaderBoardAsUserEntryDto(entries.key, entries.value.firstOrNull()?.name ?: "n/a",
                    entries.value.firstOrNull()?.groupName ?: "n/a",
                    taskScore = taskScore,
                    riddleScore = riddleScore,
                    challengeScore = challengeScore,
                    tokenScore = tokenScore,
                    totalScore = taskScore + riddleScore + challengeScore + tokenScore)
            }
            .sortedByDescending { it.totalScore }
        details.forEach { it.value.items.entries.removeAll { (k, v) -> k.isBlank() || v == 0 } }
        cachedDetailsForUsers = details.values.sortedByDescending { it.total }

        log.info("Recalculating finished")
    }

    fun getPlaceOfGroup(group: GroupEntity): Int {
        return getBoardForGroups().indexOfFirst { it.name == group.name } + 1
    }

}
