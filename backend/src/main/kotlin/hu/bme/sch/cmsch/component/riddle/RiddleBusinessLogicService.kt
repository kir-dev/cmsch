package hu.bme.sch.cmsch.component.riddle

import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.service.TimeService
import hu.bme.sch.cmsch.service.UserService
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.resilience.annotation.Retryable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.sql.SQLException

private val WHITESPACE = Regex("""[\s\p{Z}]""")

@Service
@ConditionalOnBean(RiddleComponent::class)
class RiddleBusinessLogicService(
    private val riddleCacheManager: RiddleCacheManager,
    private val userService: UserService,
    private val clock: TimeService,
    private val riddleComponent: RiddleComponent,
    private val riddleModerationService: RiddleModerationService
) : RiddleService {

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    override fun listRiddlesForUser(user: CmschUser): List<RiddleCategoryDto> {
        val categories = riddleCacheManager.findAllCategoriesByVisibleTrueAndMinRoleAtMost(user.role)
        val submissions = riddleCacheManager.findAllMappingByOwnerUserIdAndCompletedTrue(user.id)
            .groupBy { it.riddleCategoryId }
            .toMap()

        return mapRiddles(categories, submissions)
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    override fun listRiddlesForGroup(user: CmschUser, groupId: Int?): List<RiddleCategoryDto> {
        if (groupId == null)
            return listOf()

        val categories = riddleCacheManager.findAllCategoriesByVisibleTrueAndMinRoleAtMost(user.role)
        val submissions = riddleCacheManager.findAllMappingByOwnerGroupIdAndCompletedTrue(groupId)
            .groupBy { it.riddleCategoryId }
            .toMap()

        return mapRiddles(categories, submissions)
    }

    private fun mapRiddles(
        categories: List<RiddleCategoryEntity>,
        submissions: Map<Int, List<RiddleMappingEntity>>
    ) = categories.map { category ->
        val riddles = riddleCacheManager.findAllRiddleByCategoryId(category.categoryId)
        val total = riddles.size
        val nextRiddleIds = findNextTo(category.categoryId, submissions[category.categoryId] ?: listOf())

        RiddleCategoryDto(
            categoryId = category.categoryId,
            title = category.title,
            nextRiddles = nextRiddleIds,
            completed = submissions[category.categoryId]?.size ?: 0,
            total = total
        )
    }

    @Transactional(readOnly = true)
    override fun getRiddleForUser(user: CmschUser, riddleId: Int): RiddleView? {
        val riddle = riddleCacheManager.getRiddleById(riddleId) ?: return null
        riddleCacheManager.findCategoryByCategoryIdAndVisibleTrueAndMinRoleAtMost(riddle.categoryId, user.role)
            ?: return null

        if (riddle.id !in listRiddlesForUser(user).flatMap { it.nextRiddles }.map { it.id })
            return null

        val submissions = riddleCacheManager.findAllMappingByOwnerUserIdAndRiddleCategoryId(user.id, riddle.categoryId)
        val nextRiddles = findNextTo(riddle.categoryId, submissions)
        return nextRiddles.find { it.id == riddle.id }
    }

    @Transactional(readOnly = true)
    override fun getRiddleForGroup(user: CmschUser, groupId: Int?, riddleId: Int): RiddleView? {
        if (groupId == null)
            return null

        val riddle = riddleCacheManager.getRiddleById(riddleId) ?: return null
        riddleCacheManager.findCategoryByCategoryIdAndVisibleTrueAndMinRoleAtMost(riddle.categoryId, user.role)
            ?: return null

        if (riddle.id !in listRiddlesForGroup(user, user.groupId).flatMap { it.nextRiddles }.map { it.id })
            return null

        val submissions = riddleCacheManager.findAllMappingByGroupUserIdAndRiddleCategoryId(groupId, riddle.categoryId)
        val nextRiddles = findNextTo(riddle.categoryId, submissions)
        return nextRiddles.find { it.id == riddle.id }
    }

    private fun mapRiddleView(
        submissions: List<RiddleMappingEntity>,
        riddle: RiddleEntity
    ): RiddleView {
        val submission = submissions.find { it.riddleId == riddle.id }
        if (submission != null)
            return RiddleView(
                id = riddle.id,
                imageUrl = riddle.imageUrl,
                title = riddle.title,
                hint = if (submission.hintUsed) riddle.hint else null,
                solved = submission.completed,
                skipped = submission.skipped,
                creator = riddle.creator,
                firstSolver = riddle.firstSolver,
                description = riddle.description,
                skipPermitted = !submission.completed && !cannotSkip(riddle)
            )

        return RiddleView(
            id = riddle.id,
            imageUrl = riddle.imageUrl,
            title = riddle.title,
            hint = null,
            solved = false,
            skipped = false,
            creator = riddle.creator,
            firstSolver = riddle.firstSolver,
            description = riddle.description,
            skipPermitted = !cannotSkip(riddle)
        )
    }

    @Retryable(value = [SQLException::class], maxRetries = 5, delay = 500L, multiplier = 1.5)
    @Transactional(readOnly = false, isolation = Isolation.SERIALIZABLE)
    override fun unlockHintForUser(user: CmschUser, riddleId: Int): String? {
        if (!riddleComponent.hintEnabled) return null
        val riddle = riddleCacheManager.getRiddleById(riddleId) ?: return null
        riddleCacheManager.findCategoryByCategoryIdAndVisibleTrueAndMinRoleAtMost(riddle.categoryId, user.role)
            ?: return null

        val submission = riddleCacheManager.findMappingByOwnerUserIdAndRiddleId(user.id, riddleId)
        if (submission != null) {
            if (submission.completed) return null
            submission.hintUsed = true
            riddleCacheManager.updateMapping(submission)
        } else {
            val nextRiddles = getNextRiddlesUser(user, riddle)
            if (nextRiddles.find { it.id == riddle.id } == null)
                return null

            val userEntity = userService.getById(user.internalId)
            riddleCacheManager.createNewMapping(
                RiddleMappingEntity(0, riddle.id, userEntity.id, 0,
                    hintUsed = true, completed = false, skipped = false, attemptCount = 0)
            )
        }
        return riddle.hint
    }

    @Retryable(value = [SQLException::class], maxRetries = 5, delay = 500L, multiplier = 1.5)
    @Transactional(readOnly = false, isolation = Isolation.SERIALIZABLE)
    override fun unlockHintForGroup(user: CmschUser, groupId: Int?, groupName: String, riddleId: Int): String? {
        if (groupId == null)
            return null
        if (!riddleComponent.hintEnabled) return null

        val riddle = riddleCacheManager.getRiddleById(riddleId) ?: return null
        riddleCacheManager.findCategoryByCategoryIdAndVisibleTrueAndMinRoleAtMost(riddle.categoryId, user.role)
            ?: return null

        val submission = riddleCacheManager.findMappingByOwnerGroupIdAndRiddleId(groupId, riddleId)
        if (submission != null) {
            if (submission.completed) return null
            submission.hintUsed = true
            riddleCacheManager.updateMapping(submission)
        } else {
            val nextRiddles = getNextRiddlesGroup(groupId, riddle)
            if (nextRiddles.find { it.id == riddle.id } == null)
                return null

            riddleCacheManager.createNewMapping(
                RiddleMappingEntity(0, riddle.id, 0, groupId,
                    hintUsed = true, completed = false, skipped = false, attemptCount = 0)
            )
        }
        return riddle.hint
    }

    @Retryable(value = [SQLException::class], maxRetries = 5, delay = 500L, multiplier = 1.5)
    @Transactional(readOnly = false, isolation = Isolation.SERIALIZABLE, propagation = Propagation.REQUIRES_NEW)
    override fun submitRiddleForUser(
        user: CmschUser,
        riddleId: Int,
        solution: String,
        skip: Boolean
    ): RiddleSubmissionView? {
        val banStatus = riddleModerationService.getUserAndGroupBanStatus(user.internalId, user.groupId?.toString())
        if (banStatus == SubmissionModerationStatus.HARD_BAN) {
            return RiddleSubmissionView(status = RiddleSubmissionStatus.SUBMITTER_BANNED)
        }
        val riddle = riddleCacheManager.getRiddleById(riddleId) ?: return null
        riddleCacheManager.findCategoryByCategoryIdAndVisibleTrueAndMinRoleAtMost(riddle.categoryId, user.role)
            ?: return null

        if (skip && (cannotSkip(riddle) || !riddleComponent.skipEnabled))
            return RiddleSubmissionView(status = RiddleSubmissionStatus.CANNOT_SKIP)

        if (banStatus == SubmissionModerationStatus.SHADOW_BAN) {
            return RiddleSubmissionView(status = RiddleSubmissionStatus.WRONG)
        }
        val submission = riddleCacheManager.findMappingByOwnerUserIdAndRiddleId(user.id, riddleId)

        if (riddle.id !in listRiddlesForUser(user).flatMap { it.nextRiddles }.map { it.id })
            return RiddleSubmissionView(status = RiddleSubmissionStatus.NOT_SOLVABLE)

        if (submission != null) {
            if (!skip && checkSolutionIsWrong(solution, riddle)) {
                if (riddleComponent.saveFailedAttempts) {
                    submission.attemptCount += 1
                    submission.completedAt = clock.getTimeInSeconds()
                    riddleCacheManager.updateMapping(submission, lazyPersist = true)
                }
                return RiddleSubmissionView(status = RiddleSubmissionStatus.WRONG)
            }

            if (!submission.completed) {
                submission.completed = true
                submission.skipped = skip
                submission.attemptCount += 1
                submission.completedAt = clock.getTimeInSeconds()
                riddleCacheManager.updateMapping(submission)
                if (!skip && riddle.firstSolver.isBlank()) {
                    riddle.firstSolver = user.userName
                    riddleCacheManager.updateRiddle(riddle)
                }
            }
            return RiddleSubmissionView(status = RiddleSubmissionStatus.CORRECT, getNextRiddlesUser(user, riddle))

        } else {
            val nextRiddles = getNextRiddlesUser(user, riddle)
            if (nextRiddles.find { it.id == riddle.id } == null)
                return null
            val userEntity = userService.getById(user.internalId)
            if (!skip && checkSolutionIsWrong(solution, riddle)) {
                if (riddleComponent.saveFailedAttempts) {
                    riddleCacheManager.createNewMapping(
                        RiddleMappingEntity(
                            0, riddle.id, userEntity.id, 0,
                            hintUsed = false, completed = false, skipped = false,
                            completedAt = clock.getTimeInSeconds(), attemptCount = 1
                        )
                    )
                }
                return RiddleSubmissionView(status = RiddleSubmissionStatus.WRONG)
            }

            riddleCacheManager.createNewMapping(
                RiddleMappingEntity(0, riddle.id, userEntity.id, 0,
                    hintUsed = false, completed = true, skipped = skip,
                    completedAt = clock.getTimeInSeconds(), attemptCount = 1)
            )
            if (!skip && riddle.firstSolver.isBlank()) {
                riddle.firstSolver = user.userName
                riddleCacheManager.updateRiddle(riddle)
            }
            return RiddleSubmissionView(status = RiddleSubmissionStatus.CORRECT, getNextRiddlesUser(user, riddle))
        }
    }

    @Retryable(value = [SQLException::class], maxRetries = 5, delay = 500L, multiplier = 1.5)
    @Transactional(readOnly = false, isolation = Isolation.SERIALIZABLE, propagation = Propagation.REQUIRES_NEW)
    override fun submitRiddleForGroup(
        user: CmschUser,
        groupId: Int?,
        groupName: String,
        riddleId: Int,
        solution: String,
        skip: Boolean
    ): RiddleSubmissionView? {
        if (groupId == null)
            return null

        val banStatus = riddleModerationService.getUserAndGroupBanStatus(user.internalId, groupId.toString())
        if (banStatus == SubmissionModerationStatus.HARD_BAN) {
            return RiddleSubmissionView(status = RiddleSubmissionStatus.SUBMITTER_BANNED)
        }

        val riddle = riddleCacheManager.getRiddleById(riddleId) ?: return null
        riddleCacheManager.findCategoryByCategoryIdAndVisibleTrueAndMinRoleAtMost(riddle.categoryId, user.role)
            ?: return null

        if (skip && (cannotSkip(riddle) || !riddleComponent.skipEnabled))
            return RiddleSubmissionView(status = RiddleSubmissionStatus.CANNOT_SKIP)

        if (banStatus == SubmissionModerationStatus.SHADOW_BAN) {
            return RiddleSubmissionView(status = RiddleSubmissionStatus.WRONG)
        }

        if (riddle.id !in listRiddlesForGroup(user, user.groupId).flatMap { it.nextRiddles }.map { it.id })
            return RiddleSubmissionView(status = RiddleSubmissionStatus.NOT_SOLVABLE)

        val submission = riddleCacheManager.findMappingByOwnerGroupIdAndRiddleId(groupId, riddleId)
        val userSubmission = riddleCacheManager.findMappingByOwnerUserIdAndRiddleId(user.id, riddleId)
        if (submission != null) {
            if (!skip && checkSolutionIsWrong(solution, riddle)) {
                if (riddleComponent.saveFailedAttempts) {
                    submission.attemptCount += 1
                    submission.completedAt = clock.getTimeInSeconds()
                    riddleCacheManager.updateMapping(submission, lazyPersist = true)
                    if (riddleComponent.collectAttemptsByUser){
                        if (userSubmission != null){
                            userSubmission.attemptCount += 1
                            userSubmission.completedAt = submission.completedAt
                            riddleCacheManager.updateMapping(userSubmission, lazyPersist = true)
                        } else {
                            riddleCacheManager.createNewMapping(
                                RiddleMappingEntity(
                                    0, riddle.id, user.id, 0,
                                    hintUsed = false, completed = false, skipped = false,
                                    completedAt = clock.getTimeInSeconds(), attemptCount = 1
                                )
                            )
                        }
                    }
                }
                return RiddleSubmissionView(status = RiddleSubmissionStatus.WRONG)
            }

            if (!submission.completed) {
                submission.completed = true
                submission.skipped = skip
                submission.attemptCount += 1
                submission.completedAt = clock.getTimeInSeconds()
                riddleCacheManager.updateMapping(submission)
                if (!skip && riddle.firstSolver.isBlank()) {
                    riddle.firstSolver = groupName
                    riddleCacheManager.updateRiddle(riddle)
                }
                if (riddleComponent.collectAttemptsByUser) {
                    if (userSubmission != null){
                        userSubmission.completed = true
                        userSubmission.skipped = skip
                        userSubmission.attemptCount += 1
                        userSubmission.completedAt = submission.completedAt
                        riddleCacheManager.updateMapping(userSubmission, lazyPersist = true)
                    } else {
                        riddleCacheManager.createNewMapping(
                            RiddleMappingEntity(
                                0, riddle.id, user.id, 0,
                                hintUsed = false, completed = true, skipped = skip,
                                completedAt = clock.getTimeInSeconds(), attemptCount = 1
                            )
                        )
                    }
                }
            }
            return RiddleSubmissionView(status = RiddleSubmissionStatus.CORRECT, getNextRiddlesGroup(groupId, riddle))

        } else {
            val nextRiddles = getNextRiddlesGroup(groupId, riddle)
            if (nextRiddles.find { it.id == riddle.id } == null)
                return null
            if (!skip && checkSolutionIsWrong(solution, riddle)) {
                if (riddleComponent.saveFailedAttempts) {
                    riddleCacheManager.createNewMapping(
                        RiddleMappingEntity(
                            0, riddle.id, 0, groupId,
                            hintUsed = false, completed = false, skipped = false,
                            completedAt = clock.getTimeInSeconds(), attemptCount = 1
                        )
                    )
                    if (riddleComponent.collectAttemptsByUser){
                        if (userSubmission != null){
                            userSubmission.attemptCount += 1
                            userSubmission.completedAt = clock.getTimeInSeconds()
                            riddleCacheManager.updateMapping(userSubmission, lazyPersist = true)
                        } else {
                            riddleCacheManager.createNewMapping(
                                RiddleMappingEntity(
                                    0, riddle.id, user.id, 0,
                                    hintUsed = false, completed = false, skipped = false,
                                    completedAt = clock.getTimeInSeconds(), attemptCount = 1
                                )
                            )
                        }
                    }
                }
                return RiddleSubmissionView(status = RiddleSubmissionStatus.WRONG)
            }

            riddleCacheManager.createNewMapping(
                RiddleMappingEntity(0, riddle.id, 0, groupId,
                    hintUsed = false, completed = true, skipped = skip,
                    completedAt = clock.getTimeInSeconds(), attemptCount = 1
                )
            )
            if (!skip && riddle.firstSolver.isBlank()) {
                riddle.firstSolver = groupName
                riddleCacheManager.updateRiddle(riddle)
            }
            if (riddleComponent.collectAttemptsByUser) {
                if (userSubmission != null){
                    userSubmission.completed = true
                    userSubmission.skipped = skip
                    userSubmission.attemptCount += 1
                    userSubmission.completedAt = clock.getTimeInSeconds()
                    riddleCacheManager.updateMapping(userSubmission, lazyPersist = true)
                } else {
                    riddleCacheManager.createNewMapping(
                        RiddleMappingEntity(
                            0, riddle.id, user.id, 0,
                            hintUsed = false, completed = true, skipped = skip,
                            completedAt = clock.getTimeInSeconds(), attemptCount = 1
                        )
                    )
                }
            }
            return RiddleSubmissionView(status = RiddleSubmissionStatus.CORRECT, getNextRiddlesGroup(groupId, riddle))
        }
    }

    private fun cannotSkip(riddle: RiddleEntity): Boolean {
        return riddleCacheManager.countAllMappingByCompletedNotSkippedAndRiddleId(riddle.id) <
                riddleComponent.skipAfterGroupsSolved
    }

    private fun checkSolutionIsWrong(solution: String, riddle: RiddleEntity): Boolean {
        var transformedSubmittedSolution = solution.trim()
        var transformedRiddleSolution = riddle.solution

        if (riddleComponent.ignoreAccent) {
            transformedSubmittedSolution = replaceAccent(transformedSubmittedSolution)
            transformedRiddleSolution = replaceAccent(transformedRiddleSolution)
        }
        if (riddleComponent.ignoreCase) {
            transformedSubmittedSolution = transformedSubmittedSolution.lowercase()
            transformedRiddleSolution = transformedRiddleSolution.lowercase()
        }
        if (riddleComponent.ignoreWhitespace) {
            transformedSubmittedSolution = transformedSubmittedSolution
                .replace(WHITESPACE, "")
                .replace("-", "")
                .replace("&", "")
                .replace("+", "")
                .replace(",", "")
            transformedRiddleSolution = transformedRiddleSolution
                .replace(WHITESPACE, "")
                .replace("-", "")
                .replace("&", "")
                .replace("+", "")
                .replace(",", "")
        }

        val solutionList = transformedRiddleSolution.split(";").map { it.trim() }.filter { it.isNotEmpty() }

        return transformedSubmittedSolution.isEmpty() || transformedSubmittedSolution !in solutionList
    }

    private fun replaceAccent(transformedSubmittedSolution: String) = transformedSubmittedSolution
        .replace("Á", "A")
        .replace("É", "E")
        .replace("Í", "I")
        .replace("Ó", "O")
        .replace("Ö", "O")
        .replace("Ő", "O")
        .replace("Ú", "U")
        .replace("Ü", "U")
        .replace("Ű", "U")
        .replace("á", "a")
        .replace("é", "e")
        .replace("í", "i")
        .replace("ó", "o")
        .replace("ö", "o")
        .replace("ő", "o")
        .replace("ú", "u")
        .replace("ü", "u")
        .replace("ű", "u")

    private fun getNextRiddlesUser(user: CmschUser, riddle: RiddleEntity): List<RiddleView> {
        val submissions = riddleCacheManager.findAllMappingByOwnerUserIdAndRiddleCategoryId(user.id, riddle.categoryId)
        return findNextTo(riddle.categoryId, submissions)
    }

    private fun getNextRiddlesGroup(groupId: Int, riddle: RiddleEntity): List<RiddleView> {
        val submissions = riddleCacheManager.findAllMappingByGroupUserIdAndRiddleCategoryId(groupId, riddle.categoryId)
        return findNextTo(riddle.categoryId, submissions)
    }

    private fun findNextTo(
        categoryId: Int,
        submissions: List<RiddleMappingEntity>
    ): List<RiddleView> =
        riddleCacheManager.findAllRiddleByCategoryId(categoryId)
            .filter { filter -> submissions.none { it.completed && it.riddleId == filter.id } }
            .sortedBy { it.order }
            .take(riddleComponent.visibleRiddlesPerCategory.toInt())
            .map { mapRiddleView(submissions, it) }


    @Transactional(readOnly = true)
    override fun getCompletedRiddleCountUser(user: CmschUser): Int {
        val categories = riddleCacheManager.findAllCategoriesByVisibleTrueAndMinRoleAtMost(user.role).map { it.categoryId }
        return riddleCacheManager.countAllMappingByCompletedTrueAndOwnerUserIdAndRiddleCategoryIdIn(user.id, categories)
    }

    @Transactional(readOnly = true)
    override fun getCompletedRiddleCountGroup(user: CmschUser, groupId: Int?): Int {
        if (groupId == null)
            return 0
        val categories = riddleCacheManager.findAllCategoriesByVisibleTrueAndMinRoleAtMost(user.role).map { it.categoryId }
        return riddleCacheManager.countAllMappingByCompletedTrueAndOwnerGroupIdAndRiddleCategoryIdIn(groupId, categories)
    }

    @Transactional(readOnly = true)
    override fun getTotalRiddleCount(user: CmschUser): Int {
        val categories = riddleCacheManager.findAllCategoriesByVisibleTrueAndMinRoleAtMost(user.role)
            .map { it.categoryId }
        return riddleCacheManager.countAllRiddleByCategoryIdIn(categories)
    }

    @Transactional(readOnly = true)
    override fun listRiddleHistoryForUser(user: CmschUser): Map<String, List<RiddleViewWithSolution>> {
        val categories = riddleCacheManager.findAllCategoriesByVisibleTrueAndMinRoleAtMost(user.role)
        val submissions = riddleCacheManager.findAllMappingByOwnerUserIdAndCompletedTrue(user.id)
            .groupBy { riddleCacheManager.getRiddleById(it.riddleId)?.categoryId ?: 0 }
            .toMap()

        return categories.associate { category ->
            category.title to submissions.getOrDefault(category.categoryId, listOf())
                        .map { riddle -> riddle to riddleCacheManager.getRiddleById(riddle.riddleId) }
                        .sortedBy { it.second?.order }
                        .mapNotNull { it.second?.let { riddle -> mapRiddle(it.first, riddle) } }
                        .toList()
        }
    }

    @Transactional(readOnly = true)
    override fun listRiddleHistoryForGroup(user: CmschUser, groupId: Int?): Map<String, List<RiddleViewWithSolution>> {
        if (groupId == null)
            return mapOf()

        val categories = riddleCacheManager.findAllCategoriesByVisibleTrueAndMinRoleAtMost(user.role)
        val submissions = riddleCacheManager.findAllMappingByOwnerGroupIdAndCompletedTrue(groupId)
            .groupBy { riddleCacheManager.getRiddleById(it.riddleId)?.categoryId ?: 0 }
            .toMap()

        return categories.associate { category ->
            category.title to submissions.getOrDefault(category.categoryId, listOf())
                .map { riddle -> riddle to riddleCacheManager.getRiddleById(riddle.riddleId) }
                .sortedBy { it.second?.order }
                .mapNotNull { it.second?.let { riddle -> mapRiddle(it.first, riddle) } }
                .toList()
        }
    }

    private fun mapRiddle(mapping: RiddleMappingEntity, riddle: RiddleEntity): RiddleViewWithSolution {
        return RiddleViewWithSolution(
            imageUrl = riddle.imageUrl,
            title = riddle.title,
            hint = if (mapping.hintUsed) riddle.hint else "",
            solved = mapping.completed,
            skipped = mapping.skipped,
            creator = riddle.creator,
            firstSolver = riddle.firstSolver,
            solution = if (mapping.completed) riddle.solution else "",
            description = riddle.description
        )
    }

}
