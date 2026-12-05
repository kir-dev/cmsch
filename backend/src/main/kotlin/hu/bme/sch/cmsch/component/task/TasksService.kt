package hu.bme.sch.cmsch.component.task

import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.extending.TaskSubmissionListener
import hu.bme.sch.cmsch.model.RoleType
import hu.bme.sch.cmsch.model.UserEntity
import hu.bme.sch.cmsch.repository.GroupRepository
import hu.bme.sch.cmsch.repository.UserRepository
import hu.bme.sch.cmsch.service.StorageService
import hu.bme.sch.cmsch.service.TimeService
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.dao.CannotAcquireLockException
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.multipart.MultipartFile
import java.util.*
import kotlin.jvm.optionals.getOrNull

private const val target = "task"
private const val MAX_SERIALIZABLE_ATTEMPTS = 5

@Service
@ConditionalOnBean(TaskComponent::class)
class TasksService(
    private val taskRepository: TaskEntityRepository,
    private val submitted: SubmittedTaskRepository,
    private val categories: TaskCategoryRepository,
    private val clock: TimeService,
    private val taskComponent: TaskComponent,
    private val listeners: List<TaskSubmissionListener>,
    private val userRepository: UserRepository,
    private val groupRepository: GroupRepository,
    private val storageService: StorageService,
    private val transactionManager: PlatformTransactionManager
) {

    private val log = LoggerFactory.getLogger(javaClass)

    private val serializableTransaction = TransactionTemplate(transactionManager).apply {
        isolationLevel = TransactionDefinition.ISOLATION_SERIALIZABLE
    }

    private fun <T> withSerializableRetry(action: String, block: () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return serializableTransaction.execute { block() }!!
            } catch (e: CannotAcquireLockException) {
                // Postgres aborts one of the concurrent SERIALIZABLE transactions at commit time;
                // retrying in a fresh transaction succeeds once the competing one is done.
                if (++attempt >= MAX_SERIALIZABLE_ATTEMPTS) throw e
                log.warn("Serializable transaction conflict during $action, retrying ($attempt/$MAX_SERIALIZABLE_ATTEMPTS)")
                Thread.sleep(100L shl (attempt - 1))
            }
        }
    }


    @Transactional(readOnly = true)
    fun getById(id: Int): Optional<TaskEntity> {
        return taskRepository.findById(id)
    }

    @Transactional(readOnly = true)
    fun getSubmissionForUserOrNull(user: CmschUser, task: TaskEntity): SubmittedTaskEntity? {
        return submitted.findByTask_IdAndUserId(task.id, user.id).orElse(null)
    }

    @Transactional(readOnly = true)
    fun getSubmissionForGroupOrNull(groupId: Int, task: TaskEntity): SubmittedTaskEntity? {
        return submitted.findByTask_IdAndGroupId(task.id, groupId).orElse(null)
    }

    @Transactional(readOnly = true)
    fun getHighlightedOnes(groupId: Int): List<TaskEntityWrapperDto> {
        return taskRepository.findAllByHighlightedTrueAndVisibleTrue()
                .map { findSubmissionStatusForGroup(it, groupId) }
    }

    @Transactional(readOnly = true)
    fun getAllTasks() = taskRepository.findAllByVisibleTrue()

    @Transactional(readOnly = true)
    fun getAllTasksNameMaxPointView() = taskRepository.findAllTaskNameMaxPointView()

    @Transactional(readOnly = true)
    fun getAllTasksForGuests(): List<TaskEntityWrapperDto> {
        return taskRepository.findAllByVisibleTrue()
                .map { TaskEntityWrapperDto(it, TaskStatus.NOT_LOGGED_IN, "") }
    }

    @Transactional(readOnly = true)
    fun getAllTasksForGroup(groupId: Int, categoryId: Int): List<TaskEntityWrapperDto> {
        val allTasks = taskRepository.findAllByVisibleTrueAndCategoryIdOrderByOrder(categoryId)
        val taskIds = allTasks.map { it.id }
        val submissions = submitted.findAllByTask_IdInAndGroupId(taskIds, groupId).associateBy { it.task?.id ?: 0 }
        return allTasks.map { findSubmission(submissions[it.id], it) }
    }

    @Transactional(readOnly = true)
    fun getAllTasksForUser(user: CmschUser, categoryId: Int): List<TaskEntityWrapperDto> {
        val allTasks = taskRepository.findAllByVisibleTrueAndCategoryIdOrderByOrder(categoryId)
        val taskIds = allTasks.map { it.id }
        val submissions = submitted.findAllByTask_IdInAndUserId(taskIds, user.id).associateBy { it.task?.id ?: 0 }
        return allTasks.map { findSubmission(submissions[it.id], it) }
    }

    private fun findSubmissionStatusForGroup(taskEntity: TaskEntity, groupId: Int): TaskEntityWrapperDto {
        try {
            val submission = submitted.findByTask_IdAndGroupId(taskEntity.id, groupId).getOrNull()
            return findSubmission(submission, taskEntity)
        } catch (e: Exception) {
            log.error("Failed to fetch TASK_SUBMISSION: {} for group {}", taskEntity.title, groupId, e)
            throw e
        }
    }

    private fun findSubmissionStatusForUser(taskEntity: TaskEntity, user: CmschUser): TaskEntityWrapperDto {
        try {
            val submission = submitted.findByTask_IdAndUserId(taskEntity.id, user.id).getOrNull()
            return findSubmission(submission, taskEntity)
        } catch (e: Exception) {
            log.error("Failed to fetch TASK_SUBMISSION: {} for user {}", taskEntity.title, user.id, e)
            throw e
        }
    }

    private fun findSubmission(submission: SubmittedTaskEntity?, taskEntity: TaskEntity): TaskEntityWrapperDto {
        return when {
            submission == null -> TaskEntityWrapperDto(taskEntity, TaskStatus.NOT_SUBMITTED, "")
            submission.rejected -> TaskEntityWrapperDto(taskEntity, TaskStatus.REJECTED, submission.response)
            submission.approved -> TaskEntityWrapperDto(taskEntity, TaskStatus.ACCEPTED, submission.response)
            else -> TaskEntityWrapperDto(taskEntity, TaskStatus.SUBMITTED, submission.response)
        }
    }

    fun submitTaskReview(
        taskId: Int,
        userId: Int?,
        groupId: Int?,
        reviewMessage: String,
        isApproved: Boolean,
        score: Int,
        adminUserName: String
    ): Boolean {
        return withSerializableRetry("task review") {
            doSubmitTaskReview(taskId, userId, groupId, reviewMessage, isApproved, score, adminUserName)
        }
    }

    private fun doSubmitTaskReview(
        taskId: Int,
        userId: Int?,
        groupId: Int?,
        reviewMessage: String,
        isApproved: Boolean,
        score: Int,
        adminUserName: String
    ): Boolean {
        if (userId == null && groupId == null) {
            return false
        }

        val task: Optional<TaskEntity> = taskRepository.findById(taskId)
        if (!task.isPresent) {
            return false
        }

        val existingSubmission =
            if (userId == null)
                submitted.findByTask_IdAndGroupId(taskId, groupId!!)
            else
                submitted.findByTask_IdAndUserId(taskId, userId)


        val group = if (groupId != null) groupRepository.findById(groupId).getOrNull() else null
        val user = if (userId != null) userRepository.findById(userId).getOrNull() else null

        val submission: SubmittedTaskEntity = existingSubmission.getOrNull() ?: SubmittedTaskEntity(
            0, task.get(), groupId, group?.name ?: "",
            userId, user?.fullNameWithAlias ?: "",
            task.get().categoryId,
        )
        submission.apply {
            approved = isApproved
            rejected = !isApproved
            this.score = score
            response = reviewMessage
        }

        submission.addSubmissionHistory(
            date = clock.getTimeInSeconds(),
            submitterName = adminUserName,
            adminResponse = true,
            content = reviewMessage,
            status = "$score pont | értékelve",
            type = "OTHER",
            contentUrl = ""
        )
        submitted.save(submission)

        return true
    }

    fun submitTaskForGroup(answer: TaskSubmissionDto, file: MultipartFile?, user: CmschUser): TaskSubmissionStatus {
        val storedFile = storeOnce(file)
        return withSerializableRetry("task submission") { doSubmitTaskForGroup(answer, file, storedFile, user) }
    }

    private fun doSubmitTaskForGroup(
        answer: TaskSubmissionDto,
        file: MultipartFile?,
        storedFile: Lazy<String?>,
        user: CmschUser
    ): TaskSubmissionStatus {
        val groupId = user.groupId
            ?: return TaskSubmissionStatus.NO_ASSOCIATE_GROUP
        val task = taskRepository.findById(answer.taskId).orElse(null)
            ?: return TaskSubmissionStatus.INVALID_TASK_ID

        val now = clock.getTimeInSeconds()
        if (task.availableFrom > now || task.availableTo < now) {
            return TaskSubmissionStatus.TOO_EARLY_OR_LATE
        }
        if ((user.role.value < task.minRole.value || user.role.value > task.maxRole.value) && !user.isAdmin()) {
            log.warn("User ${user.userName} wants to access protected task '${task.title}'")
            return TaskSubmissionStatus.NO_PERMISSION
        }
        checkVisibilityAndCategory(task, user, now)?.let { return it }

        val previous = submitted.findByTask_IdAndGroupId(answer.taskId, groupId)
        if (previous.isPresent) {
            val submission = previous.get()
            if (submission.approved && !taskComponent.resubmissionEnabled)
                return TaskSubmissionStatus.ALREADY_APPROVED
            if (!submission.rejected && !taskComponent.resubmissionEnabled)
                return TaskSubmissionStatus.ALREADY_SUBMITTED
            return updateSubmission(user, task, answer, file, storedFile, submission)

        } else {
            return newSubmission(task, answer, groupId, null, user, file, storedFile)
        }
    }

    fun submitTaskForUser(answer: TaskSubmissionDto, file: MultipartFile?, user: CmschUser): TaskSubmissionStatus {
        val storedFile = storeOnce(file)
        return withSerializableRetry("task submission") { doSubmitTaskForUser(answer, file, storedFile, user) }
    }

    private fun doSubmitTaskForUser(
        answer: TaskSubmissionDto,
        file: MultipartFile?,
        storedFile: Lazy<String?>,
        user: CmschUser
    ): TaskSubmissionStatus {
        val task = taskRepository.findById(answer.taskId).orElse(null)
            ?: return TaskSubmissionStatus.INVALID_TASK_ID

        val now = clock.getTimeInSeconds()
        if (task.availableFrom > now || task.availableTo < now) {
            return TaskSubmissionStatus.TOO_EARLY_OR_LATE
        }
        if ((user.role.value < task.minRole.value || user.role.value > task.maxRole.value) && !user.isAdmin()) {
            log.warn("User ${user.userName} wants to access protected task '${task.title}'")
            return TaskSubmissionStatus.NO_PERMISSION
        }
        checkVisibilityAndCategory(task, user, now)?.let { return it }

        val previous = submitted.findByTask_IdAndUserId(answer.taskId, user.id)
        if (previous.isPresent) {
            val submission = previous.get()
            if (submission.approved && !taskComponent.resubmissionEnabled)
                return TaskSubmissionStatus.ALREADY_APPROVED
            if (!submission.rejected && !taskComponent.resubmissionEnabled)
                return TaskSubmissionStatus.ALREADY_SUBMITTED
            return updateSubmission(user, task, answer, file, storedFile, submission)

        } else {
            return newSubmission(task, answer, null, user.id, user, file, storedFile)
        }
    }

    private fun newSubmission(
        task: TaskEntity,
        answer: TaskSubmissionDto,
        groupId: Int?,
        userId: Int?,
        user: CmschUser,
        file: MultipartFile?,
        storedFile: Lazy<String?>
    ): TaskSubmissionStatus {

        val groupName = if (groupId != null) user.groupName else null
        val userName = if (userId != null) user.userName else null

        when (task.type) {
            TaskType.TEXT -> {
                if (answer.textAnswer.isBlank())
                    return TaskSubmissionStatus.EMPTY_ANSWER

                val submission = SubmittedTaskEntity(
                    0, task, groupId, groupName ?: "",
                    userId, userName ?: "",
                    task.categoryId,
                    textAnswerLob = answer.textAnswer,
                    imageUrlAnswer = "",
                    fileUrlAnswer = "",
                    approved = false, rejected = false, score = 0
                ).addSubmissionHistory(
                    date = clock.getTimeInSeconds(),
                    submitterName = user.userName,
                    adminResponse = false,
                    content = answer.textAnswer,
                    contentUrl = "",
                    status = "0 pont | beadva",
                    type = "TEXT"
                )
                submitted.save(submission)
                listeners.forEach { it.onTaskSubmit(user, task, submission) }
                return TaskSubmissionStatus.OK

            }
            TaskType.IMAGE -> {
                if (file == null || imageFileNameInvalid(file))
                    return TaskSubmissionStatus.INVALID_IMAGE

                val fileName = storedFile.value ?: return TaskSubmissionStatus.INVALID_IMAGE

                val submission = SubmittedTaskEntity(
                    0, task, groupId, groupName ?: "",
                    userId, userName ?: "",
                    task.categoryId,
                    textAnswerLob = "",
                    imageUrlAnswer = fileName,
                    fileUrlAnswer = "",
                    response = "", approved = false, rejected = false, score = 0
                ).addSubmissionHistory(
                    date = clock.getTimeInSeconds(),
                    submitterName = user.userName,
                    adminResponse = false,
                    content = "",
                    contentUrl = fileName,
                    status = "0 pont | beadva",
                    type = "IMAGE"
                )
                submitted.save(submission)
                listeners.forEach { it.onTaskSubmit(user, task, submission) }
                return TaskSubmissionStatus.OK

            }
            TaskType.BOTH -> {
                if (file != null && imageFileNameInvalid(file))
                    return TaskSubmissionStatus.INVALID_IMAGE
                val fileName = if (file != null) storedFile.value ?: return TaskSubmissionStatus.INVALID_IMAGE else ""

                val submission = SubmittedTaskEntity(
                    0, task, groupId, groupName ?: "",
                    userId, userName ?: "",
                    task.categoryId,
                    textAnswerLob = answer.textAnswer,
                    imageUrlAnswer = fileName,
                    fileUrlAnswer = "",
                    response = "", approved = false, rejected = false, score = 0
                ).addSubmissionHistory(
                    date = clock.getTimeInSeconds(),
                    submitterName = user.userName,
                    adminResponse = false,
                    content = answer.textAnswer,
                    contentUrl = fileName,
                    status = "0 pont | beadva",
                    type = "BOTH"
                )
                submitted.save(submission)
                listeners.forEach { it.onTaskSubmit(user, task, submission) }
                return TaskSubmissionStatus.OK

            }
            TaskType.ONLY_PDF -> {
                if (file == null || pdfFileNameInvalid(file))
                    return TaskSubmissionStatus.INVALID_PDF

                val fileName = storedFile.value ?: return TaskSubmissionStatus.INVALID_PDF

                val submission = SubmittedTaskEntity(
                    0, task, groupId, groupName ?: "",
                    userId, userName ?: "",
                    task.categoryId,
                    textAnswerLob = "",
                    imageUrlAnswer = "",
                    fileUrlAnswer = fileName,
                    response = "", approved = false, rejected = false, score = 0
                ).addSubmissionHistory(
                    date = clock.getTimeInSeconds(),
                    submitterName = user.userName,
                    adminResponse = false,
                    content = "",
                    contentUrl = fileName,
                    status = "0 pont | beadva",
                    type = "PDF"
                )
                submitted.save(submission)
                listeners.forEach { it.onTaskSubmit(user, task, submission) }
                return TaskSubmissionStatus.OK
            }
            TaskType.ONLY_ZIP -> {
                if (file == null || zipFileNameInvalid(file))
                    return TaskSubmissionStatus.INVALID_ZIP

                val fileName = storedFile.value ?: return TaskSubmissionStatus.INVALID_ZIP

                val submission = SubmittedTaskEntity(
                    0, task, groupId, groupName ?: "",
                    userId, userName ?: "",
                    task.categoryId,
                    textAnswerLob = "",
                    imageUrlAnswer = "",
                    fileUrlAnswer = fileName,
                    response = "", approved = false, rejected = false, score = 0
                ).addSubmissionHistory(
                    date = clock.getTimeInSeconds(),
                    submitterName = user.userName,
                    adminResponse = false,
                    content = "",
                    contentUrl = fileName,
                    status = "0 pont | beadva",
                    type = "ZIP"
                )
                submitted.save(submission)
                listeners.forEach { it.onTaskSubmit(user, task, submission) }
                return TaskSubmissionStatus.OK
            }
        }
    }

    private fun updateSubmission(
        user: CmschUser,
        task: TaskEntity,
        answer: TaskSubmissionDto,
        file: MultipartFile?,
        storedFile: Lazy<String?>,
        submission: SubmittedTaskEntity
    ): TaskSubmissionStatus {

        when (task.type) {
            TaskType.TEXT -> {
                if (answer.textAnswer.isBlank())
                    return TaskSubmissionStatus.EMPTY_ANSWER

                submission.textAnswerLob = answer.textAnswer
                submission.rejected = false
                submission.approved = false
                submission.addSubmissionHistory(
                    date = clock.getTimeInSeconds(),
                    submitterName = user.userName,
                    adminResponse = false,
                    content = answer.textAnswer,
                    status = "${submission.score} pont | beadva",
                    type = "TEXT",
                    contentUrl = ""
                )
                submitted.save(submission)
                listeners.forEach { it.onTaskUpdate(user, task, submission) }
                return TaskSubmissionStatus.OK

            }
            TaskType.IMAGE -> {
                if (file == null || imageFileNameInvalid(file))
                    return TaskSubmissionStatus.INVALID_IMAGE
                val fileName = storedFile.value ?: return TaskSubmissionStatus.INVALID_IMAGE

                submission.imageUrlAnswer = fileName
                submission.rejected = false
                submission.approved = false
                submission.addSubmissionHistory(
                    date = clock.getTimeInSeconds(),
                    submitterName = user.userName,
                    adminResponse = false,
                    content = "",
                    contentUrl = fileName,
                    status = "${submission.score} pont | beadva",
                    type = "IMAGE"
                )
                submitted.save(submission)
                listeners.forEach { it.onTaskUpdate(user, task, submission) }
                return TaskSubmissionStatus.OK

            }
            TaskType.BOTH -> {
                if (file != null) {
                    if (imageFileNameInvalid(file))
                        return TaskSubmissionStatus.INVALID_IMAGE
                    submission.imageUrlAnswer = storedFile.value ?: return TaskSubmissionStatus.INVALID_IMAGE
                }
                submission.textAnswerLob = answer.textAnswer
                submission.rejected = false
                submission.approved = false
                submission.addSubmissionHistory(
                    date = clock.getTimeInSeconds(),
                    submitterName = user.userName,
                    adminResponse = false,
                    content = answer.textAnswer,
                    contentUrl = submission.imageUrlAnswer,
                    status = "${submission.score} pont | beadva",
                    type = "IMAGE"
                )
                submitted.save(submission)
                listeners.forEach { it.onTaskUpdate(user, task, submission) }
                return TaskSubmissionStatus.OK

            }
            TaskType.ONLY_PDF -> {
                if (file == null || pdfFileNameInvalid(file))
                    return TaskSubmissionStatus.INVALID_PDF
                val fileName = storedFile.value ?: return TaskSubmissionStatus.INVALID_PDF

                submission.fileUrlAnswer = fileName
                submission.rejected = false
                submission.approved = false
                submission.addSubmissionHistory(
                    date = clock.getTimeInSeconds(),
                    submitterName = user.userName,
                    adminResponse = false,
                    content = "",
                    contentUrl = fileName,
                    status = "${submission.score} pont | beadva",
                    type = "PDF"
                )
                submitted.save(submission)
                listeners.forEach { it.onTaskUpdate(user, task, submission) }
                return TaskSubmissionStatus.OK

            }
            TaskType.ONLY_ZIP -> {
                if (file == null || zipFileNameInvalid(file))
                    return TaskSubmissionStatus.INVALID_ZIP
                val fileName = storedFile.value ?: return TaskSubmissionStatus.INVALID_ZIP

                submission.fileUrlAnswer = fileName
                submission.rejected = false
                submission.approved = false
                submission.addSubmissionHistory(
                    date = clock.getTimeInSeconds(),
                    submitterName = user.userName,
                    adminResponse = false,
                    content = "",
                    contentUrl = fileName,
                    status = "${submission.score} pont | beadva",
                    type = "ZIP"
                )
                submitted.save(submission)
                listeners.forEach { it.onTaskUpdate(user, task, submission) }
                return TaskSubmissionStatus.OK
            }
        }
    }

    /**
     * Saves the uploaded file at most once, on first use, so a retried transaction does not store it again.
     * The value is null when there is no file or the storage could not save it.
     */
    private fun storeOnce(file: MultipartFile?): Lazy<String?> = lazy {
        file?.let { storageService.saveObjectWithRandomName(target, it).getOrNull()?.takeIf { name -> name.isNotBlank() } }
    }

    private fun checkVisibilityAndCategory(task: TaskEntity, user: CmschUser, now: Long): TaskSubmissionStatus? {
        if (!task.visible)
            return TaskSubmissionStatus.INVALID_TASK_ID
        if (user.isAdmin())
            return null
        val category = categories.findAllByCategoryId(task.categoryId).firstOrNull()
            ?: return null
        if (category.availableFrom > now || category.availableTo < now)
            return TaskSubmissionStatus.TOO_EARLY_OR_LATE
        if (user.role.value < category.minRole.value || user.role.value > category.maxRole.value) {
            log.warn("User ${user.userName} wants to submit to protected category '${category.name}'")
            return TaskSubmissionStatus.NO_PERMISSION
        }
        return null
    }

    private fun imageFileNameInvalid(file: MultipartFile): Boolean {
        return file.originalFilename == null || (
                !file.originalFilename!!.lowercase().endsWith(".png")
                        && !file.originalFilename!!.lowercase().endsWith(".jpg")
                        && !file.originalFilename!!.lowercase().endsWith(".jpeg")
                        && !file.originalFilename!!.lowercase().endsWith(".gif")
                        && !file.originalFilename!!.lowercase().endsWith(".webp")
                )
    }

    private fun pdfFileNameInvalid(file: MultipartFile): Boolean {
        return file.originalFilename == null || (!file.originalFilename!!.lowercase().endsWith(".pdf"))
    }

    private fun zipFileNameInvalid(file: MultipartFile): Boolean {
        return file.originalFilename == null || (!file.originalFilename!!.lowercase().endsWith(".zip"))
    }

    @Transactional(readOnly = true)
    fun getCategoriesForGroupInRange(groupId: Int, now: Long, advertisedOnly: Boolean = false, userRole: RoleType): List<TaskCategoryDto> {

        val submissionSummaries = submitted.findSubmissionSummaryByGroupId(groupId)
        val submissionByCategory = submissionSummaries.associateBy({ it.categoryId }, { it })

        val taskCountList = taskRepository.findTaskCountByCategory()
        val taskCountByCategory = taskCountList.associate { it.categoryId to it.count.toInt() }

        val allCategories = if (advertisedOnly) {
            categories.findAllByAdvertisedTrueAndAvailableFromLessThanAndAvailableToGreaterThan(now, now)
        } else {
            categories.findAllByAvailableFromLessThanAndAvailableToGreaterThan(now, now)
        }

        return allCategories
            .filter { userRole.isAdmin || (userRole.value >= it.minRole.value && userRole.value <= it.maxRole.value) }
            .map { category ->
                val submissionSummary = submissionByCategory[category.categoryId]
                val taskCount = taskCountByCategory[category.categoryId] ?: 0

                TaskCategoryDto(
                    name = category.name,
                    categoryId = category.categoryId,
                    availableFrom = category.availableFrom,
                    availableTo = category.availableTo,
                    type = category.type,

                    sum = taskCount,
                    approved = submissionSummary?.approved?.toInt() ?: 0,
                    rejected = submissionSummary?.rejected?.toInt() ?: 0,
                    notGraded = submissionSummary?.notGraded?.toInt() ?: 0
                )
            }
            .sortedBy { it.categoryId }
    }

    @Transactional(readOnly = true)
    fun getCategoriesForUserInTimeRange(userId: Int, now: Long, userRole: RoleType): List<TaskCategoryDto> {
        val submissionSummaries = submitted.findSubmissionSummaryByUserId(userId)
        val submissionByCategory = submissionSummaries.associateBy({ it.categoryId }, { it })

        val taskCountList = taskRepository.findTaskCountByCategory()
        val taskCountByCategory = taskCountList.associate { it.categoryId to it.count.toInt() }

        val allCategories = categories.findAllByAvailableFromLessThanAndAvailableToGreaterThan(now, now)

        return allCategories
            .filter { userRole.isAdmin || (userRole.value >= it.minRole.value && userRole.value <= it.maxRole.value) }
            .map { category ->
                val submissionSummary = submissionByCategory[category.categoryId]
                val taskCount = taskCountByCategory[category.categoryId] ?: 0

                TaskCategoryDto(
                    name = category.name,
                    categoryId = category.categoryId,
                    availableFrom = category.availableFrom,
                    availableTo = category.availableTo,
                    type = category.type,

                    sum = taskCount,
                    approved = submissionSummary?.approved?.toInt() ?: 0,
                    rejected = submissionSummary?.rejected?.toInt() ?: 0,
                    notGraded = submissionSummary?.notGraded?.toInt() ?: 0
                )
            }
            .sortedBy { it.categoryId }
    }

    @Transactional(readOnly = true)
    fun getCategoryName(categoryId: Int): String {
        return categories.findAllByCategoryId(categoryId).map { it.name }.firstOrNull() ?: "Nincs ilyen"
    }

    @Transactional(readOnly = true)
    fun getCategoryAvailableFrom(categoryId: Int): Long {
        return categories.findAllByCategoryId(categoryId).map { it.availableFrom }.firstOrNull() ?: 0
    }

    @Transactional(readOnly = true)
    fun getCategory(categoryId: Int): TaskCategoryEntity? {
        return categories.findAllByCategoryId(categoryId).firstOrNull()
    }

    @Transactional(readOnly = true)
    fun getAllSubmissions(groupId: Int): List<SubmittedTaskEntity> {
        return submitted.findAllByGroupId(groupId)
    }

    @Transactional(readOnly = true)
    fun getAllCategories(): List<TaskCategoryEntity> {
        return categories.findAll()
            .sortedBy { it.categoryId }
    }

    @Transactional(readOnly = true)
    fun getTotalTasksForUser(user: UserEntity): Int {
        return taskRepository.countAllByVisibleTrue()
    }

    @Transactional(readOnly = true)
    fun getSubmittedTasksForUser(user: CmschUser): Int {
        return submitted.countAllByUserIdAndRejectedFalseAndApprovedFalse(user.id)
    }

    @Transactional(readOnly = true)
    fun getCompletedTasksForUser(user: CmschUser): Int {
        return submitted.countAllByUserIdAndRejectedFalseAndApprovedTrue(user.id)
    }

    @Transactional(readOnly = true)
    fun getTasksThatNeedsToBeCompleted(user: UserEntity): List<String> {
        return categories.findAllByType(TaskCategoryType.PROFILE_REQUIRED)
            .flatMap { taskRepository.findAllByCategoryIdAndVisibleTrue(it.categoryId) }
            .filter { task -> submitted.findByTask_IdAndUserId(task.id, user.id)
                .map { !it.approved }
                .orElse(true)
            }
            .map { it.title }
    }

}
