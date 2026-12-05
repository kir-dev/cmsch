package hu.bme.sch.cmsch.controller.admin

import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonInclude
import tools.jackson.databind.ObjectMapper
import hu.bme.sch.cmsch.admin.*
import hu.bme.sch.cmsch.component.ComponentBase
import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.model.IdentifiableEntity
import hu.bme.sch.cmsch.model.ManagedEntity
import hu.bme.sch.cmsch.repository.EntityPageDataSource
import hu.bme.sch.cmsch.service.*
import hu.bme.sch.cmsch.service.ImplicitPermissions.PERMISSION_NOBODY
import hu.bme.sch.cmsch.util.EDIT_PERMISSION_CHECK_AUDIT
import hu.bme.sch.cmsch.util.getUser
import hu.bme.sch.cmsch.util.permissionDenied
import hu.bme.sch.cmsch.util.transaction
import hu.bme.sch.cmsch.util.setDownloadFileName
import jakarta.annotation.PostConstruct
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.core.env.Environment
import org.springframework.http.MediaType
import org.springframework.security.core.Authentication
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.*
import org.springframework.web.multipart.MultipartFile
import org.springframework.web.multipart.MultipartRequest
import java.lang.reflect.Method
import java.util.*
import java.util.function.Supplier
import kotlin.jvm.optionals.getOrNull
import kotlin.reflect.KClass
import kotlin.reflect.KMutableProperty1
import kotlin.reflect.KProperty1

data class ControlAction(
    val name: String,
    val endpoint: String,
    val icon: String,

    @get:JsonIgnore
    val permission: PermissionValidator,

    val order: Int,
    val newPage: Boolean = false,
    var usageString: String = "",
    var basic: Boolean = false,

    /** Rendered as a small POST form (with the CSRF token) instead of a link; left out of the JSON while false. */
    @get:JsonInclude(JsonInclude.Include.NON_DEFAULT)
    val post: Boolean = false,
)

data class ButtonAction(
    val name: String,
    val target: String,

    @get:JsonIgnore
    val permission: PermissionValidator,
    val order: Int,
    val icon: String,
    val primary: Boolean = false,
    val newPage: Boolean = false
)

data class SearchSettings(
    val rows: List<String>,
    val displayNames: List<String>,
    val fuzzy: Boolean,
)

inline fun <reified T> calculateSearchSettings(fuzzy: Boolean): SearchSettings {
    return SearchSettings(
        rows = T::class.java.declaredMethods
            .filter { field -> filterForSearchableFields(field) }
            .map { field -> field.name
                .removePrefix("get")
                .removeSuffix("\$annotations")
                .replaceFirstChar { it.lowercase(Locale.getDefault()) }
            },
        displayNames = T::class.java.declaredMethods
            .filter { field -> filterForSearchableFields(field) }
            .map { field -> field.getAnnotationsByType(GenerateOverview::class.java).firstOrNull()?.columnName ?: "" },
        fuzzy = fuzzy)
}

fun filterForSearchableFields(field: Method): Boolean {
    val overviewAnnotation = field.getAnnotationsByType(GenerateOverview::class.java).firstOrNull()
        ?: return false
    return overviewAnnotation.visible
            && overviewAnnotation.useForSearch
            && (overviewAnnotation.renderer == OverviewType.TEXT
                || overviewAnnotation.renderer == OverviewType.NUMBER
            )
}

const val INVALID_ID_ERROR = "Object with this id was not found in the database"

open class OneDeepEntityPage<T : IdentifiableEntity>(
    val view: String,
    internal val classType: KClass<T>,
    private val supplier: Supplier<T>,
    internal val titleSingular: String,
    internal val titlePlural: String,
    internal val description: String,

    services: EntityPageServices,
    internal val dataSource: EntityPageDataSource<T, Int>,
    internal val component: ComponentBase,
    internal val entitySourceMapping: Map<String, (T?) -> List<String>> =
        mapOf(Nothing::class.simpleName!! to { listOf() }),

    val showPermission: PermissionValidator,
    val createPermission: PermissionValidator,
    val editPermission: PermissionValidator,
    val deletePermission: PermissionValidator,

    internal val showEnabled: Boolean = true,
    internal val createEnabled: Boolean = false,
    internal val editEnabled: Boolean = false,
    internal val deleteEnabled: Boolean = false,
    internal val importEnabled: Boolean = true,
    internal val exportEnabled: Boolean = true,
    internal val duplicateEnabled: Boolean = createEnabled,

    private val adminMenuCategory: String? = null,
    private val adminMenuIcon: String = "check_box_outline_blank",
    private val adminMenuPriority: Int = 1,
    private var ignoreFromMenu: Boolean = false,

    internal val controlActions: MutableList<ControlAction> = mutableListOf(),
    internal val buttonActions: MutableList<ButtonAction> = mutableListOf(),
    internal val searchSettings: SearchSettings? = null
) {

    internal var transactionManager: PlatformTransactionManager = services.transactionManager
    internal val importService: ImportService = services.importService
    internal val adminMenuService: AdminMenuService = services.adminMenuService
    internal val storageService: StorageService = services.storageService
    internal val auditLog: AuditLogService = services.auditLog
    internal val objectMapper: ObjectMapper = services.objectMapper
    private val env: Environment = services.env

    private val log = LoggerFactory.getLogger(javaClass)
    internal val descriptor = OverviewBuilder(classType)

    @PostConstruct
    fun init() {
        if (!ignoreFromMenu) {
            val category = adminMenuCategory ?: component.javaClass.simpleName
            adminMenuService.registerEntry(
                category, AdminMenuEntry(
                    titlePlural,
                    adminMenuIcon,
                    "/admin/control/$view",
                    adminMenuPriority,
                    showPermission
                )
            )
        }

        val resourceButton = when {
            importEnabled && !exportEnabled -> "Import" to createPermission
            !importEnabled && exportEnabled -> "Export" to showPermission
            importEnabled -> "Import / Export" to createPermission
            else -> null
        }
        resourceButton?.let { (name, permission) ->
            buttonActions.add(ButtonAction(name, "resource", permission, 200, "upload_file", false))
        }
        if (createEnabled) {
            buttonActions.add(ButtonAction(
                "Új $titleSingular",
                "create",
                createPermission,
                100,
                "add_box",
                true
            ))
            if (duplicateEnabled) {
                controlActions.add(ControlAction(
                    "Másolat készítése",
                    "duplicate/{id}",
                    "content_copy",
                    createPermission,
                    150,
                    usageString = "Új bejegyzés létrehozása meglévő alapján",
                    basic = true
                ))
            }
        }

        if (editEnabled) {
            controlActions.add(ControlAction(
                "Szerkesztés",
                "edit/{id}",
                "edit",
                editPermission,
                100,
                usageString = "Bejegyzés szerkesztése",
                basic = true
            ))
        }
        if (showEnabled) {
            controlActions.add(ControlAction(
                "Megtekintés",
                "show/{id}",
                "visibility",
                showPermission,
                50,
                usageString = "Bejegyzés megnyitása",
                basic = true
            ))
        }

        if (deleteEnabled) {
            controlActions.add(ControlAction(
                "Törlés",
                "delete/{id}",
                "delete",
                deletePermission,
                200,
                usageString = "Bejegyzés törlése",
                basic = true
            ))
            buttonActions.add(ButtonAction(
                "Összes törlése",
                "purge",
                deletePermission,
                300,
                "delete_forever",
                false
            ))
        }

        val instance = supplier.get()
        if (instance is ManagedEntity) {
            val config = instance.getEntityConfig(env)
            if (config != null) {
                buttonActions.add(ButtonAction(
                    "Típus adatok",
                    "entity/${config.name}",
                    showPermission,
                    400,
                    "database",
                    false
                ))
            }
        }

        controlActions.sortBy { it.order }
        buttonActions.sortBy { it.order }
    }

    /** Renders admin403 showing [permission] and audits the denial with it. */
    protected fun forbidden(
        model: Model,
        user: CmschUser,
        endpoint: String,
        permission: PermissionValidator,
    ): String = permissionDenied(
        model, user, adminMenuService, auditLog, component.component, endpoint, permission.permissionString
    )

    /** Renders admin403 after a failed `editPermissionCheck()`; no permission is shown on the page. */
    protected fun forbiddenByEditCheck(model: Model, user: CmschUser, endpoint: String): String = permissionDenied(
        model, user, adminMenuService, auditLog, component.component, endpoint,
        EDIT_PERMISSION_CHECK_AUDIT, shownPermission = null
    )

    /** Renders the details form; [id] is left out of the model when null (create, duplicate). */
    internal fun renderDetails(
        model: Model,
        user: CmschUser,
        data: T?,
        id: Int?,
        editMode: Boolean,
        duplicateMode: Boolean = false,
        readOnly: Boolean = false,
    ): String {
        renderDetailsPage(
            model, user, view, titleSingular, id, descriptor.getInputs(), entitySourceMapping, data,
            editMode, duplicateMode, readOnly
        )
        onDetailsView(user, model)
        return "details"
    }

    private fun notFound(model: Model, user: CmschUser): String {
        model.addAttribute("error", INVALID_ID_ERROR)
        model.addAttribute("user", user)
        return "admin404"
    }

    @GetMapping("")
    open fun view(model: Model, auth: Authentication): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (showPermission.validate(user).not()) {
            return forbidden(model, user, "GET /$view", showPermission)
        }

        val columns = descriptor.getColumns()
        val overview = transactionManager.transaction(readOnly = true) { fetchOverview(user) }
        val rows = descriptor.getTableData(filterOverview(user, overview))
        return renderOverview(model, user, columns, rows, controlActions, searchSettings)
    }

    /**
     * Renders overview4 from already fetched [columns] and [rows]. The search settings attribute is left out when
     * [withSearchSettings] is false (TwoDeep outer list), the permission attributes when [withPermissionInfo] is false.
     * [buttons] are filtered by the user's permissions.
     */
    internal fun renderOverview(
        model: Model,
        user: CmschUser,
        columns: Any,
        rows: Any,
        actions: List<ControlAction>,
        searchSettings: SearchSettings?,
        withSearchSettings: Boolean = true,
        title: String = titlePlural,
        titleSingular: String = this.titleSingular,
        description: String = this.description,
        buttons: List<ButtonAction> = buttonActions,
        withPermissionInfo: Boolean = true,
    ): String {
        renderOverviewPage(
            model, user, view, title, titleSingular, description, columns, rows,
            actions, buttons.filter { it.permission.validate(user) }
        )
        if (withSearchSettings)
            model.addAttribute("searchSettings", searchSettings)

        if (withPermissionInfo)
            attachPermissionInfo(model)

        return "overview4"
    }

    internal fun attachPermissionInfo(model: Model) {
        if (showEnabled && showPermission != PERMISSION_NOBODY)
            model.addAttribute("permissionShow", showPermission.permissionString)

        if (editEnabled && editPermission != PERMISSION_NOBODY)
            model.addAttribute("permissionEdit", editPermission.permissionString)

        if (createEnabled && createPermission != PERMISSION_NOBODY)
            model.addAttribute("permissionCreate", createPermission.permissionString)

        if (deleteEnabled && deletePermission != PERMISSION_NOBODY)
            model.addAttribute("permissionDelete", deletePermission.permissionString)

        model.addAttribute("importEnabled", importEnabled)
        model.addAttribute("exportEnabled", exportEnabled)
    }

    @GetMapping("/edit/{id}")
    fun edit(@PathVariable id: Int, model: Model, auth: Authentication): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (editPermission.validate(user).not()) {
            return forbidden(model, user, "GET /$view/edit/$id", editPermission)
        }

        if (!editEnabled)
            return "redirect:/admin/control/$view"

        val entity = transactionManager.transaction(readOnly = true) { dataSource.findById(id) }
        if (entity.isEmpty)
            return notFound(model, user)

        val actualEntity = onPreEdit(entity.orElseThrow())
        model.addAttribute("data", actualEntity)
        if (!editPermissionCheck(user, actualEntity, null)) {
            return forbiddenByEditCheck(model, user, "GET /$view/edit/$id")
        }

        return renderDetails(model, user, actualEntity, id, editMode = true)
    }

    @GetMapping("/show/{id}")
    fun show(@PathVariable id: Int, model: Model, auth: Authentication): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (showPermission.validate(user).not()) {
            return forbidden(model, user, "GET /$view/show/$id", showPermission)
        }

        if (!showEnabled)
            return "redirect:/admin/control/$view"

        val entity = transactionManager.transaction(readOnly = true) { dataSource.findById(id) }
        if (entity.isEmpty)
            return notFound(model, user)

        // Rows hidden from the user's list must not be reachable by id either
        if (filterOverview(user, listOf(entity.orElseThrow())).none())
            return forbiddenByEditCheck(model, user, "GET /$view/show/$id")

        return renderDetails(model, user, entity.orElseThrow(), id, editMode = true, readOnly = true)
    }

    @GetMapping("/create")
    fun create(model: Model, auth: Authentication): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (createPermission.validate(user).not()) {
            return forbidden(model, user, "GET /$view/create", createPermission)
        }

        if (createEnabled.not())
            return "redirect:/admin/control/$view"

        return renderDetails(model, user, null, null, editMode = false)
    }

    @GetMapping("/duplicate/{id}")
    fun duplicate(model: Model, auth: Authentication, @PathVariable id: Int): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (createPermission.validate(user).not()) {
            return forbidden(model, user, "GET /$view/duplicate/$id", createPermission)
        }
        if (showPermission.validate(user).not()) {
            return forbidden(model, user, "GET /$view/duplicate/$id", showPermission)
        }

        if (duplicateEnabled.not())
            return "redirect:/admin/control/$view"

        val entity = transactionManager.transaction(readOnly = true) { dataSource.findById(id) }
        if (entity.isEmpty)
            return notFound(model, user)

        if (filterOverview(user, listOf(entity.orElseThrow())).none())
            return forbiddenByEditCheck(model, user, "GET /$view/duplicate/$id")

        return renderDetails(model, user, entity.orElseThrow(), null, editMode = false, duplicateMode = true)
    }

    @GetMapping("/delete/{id}")
    fun deleteConfirm(@PathVariable id: Int, model: Model, auth: Authentication): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (deletePermission.validate(user).not()) {
            return forbidden(model, user, "GET /$view/delete/$id", deletePermission)
        }

        if (!deleteEnabled)
            return "redirect:/admin/control/$view"

        model.addAttribute("title", titleSingular)
        model.addAttribute("view", view)
        model.addAttribute("id", id)
        model.addAttribute("user", user)

        val entity = transactionManager.transaction(readOnly = true) { dataSource.findById(id) }
        if (entity.isEmpty)
            return notFound(model, user)

        val actualEntity = entity.orElseThrow()
        model.addAttribute("item", actualEntity.toString())
        if (!editPermissionCheck(user, actualEntity, null)) {
            return forbiddenByEditCheck(model, user, "GET /$view/delete/$id")
        }
        return "delete"
    }

    @PostMapping("/delete/{id}")
    fun delete(@PathVariable id: Int, model: Model, auth: Authentication): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)

        if (deletePermission.validate(user).not()) {
            return forbidden(model, user, "POST /$view/delete/$id", deletePermission)
        }

        if (!deleteEnabled)
            return "redirect:/admin/control/$view"

        val result = transactionManager.transaction(readOnly = false, isolation = TransactionDefinition.ISOLATION_REPEATABLE_READ) {
            val entity = dataSource.findById(id).getOrNull()
            if (entity == null)
                return@transaction notFound(model, user)
            if (!editPermissionCheck(user, entity, null)) {
                return@transaction forbiddenByEditCheck(model, user, "POST /$view/delete/$id")
            }

            auditLog.delete(user, component.component, "delete ${entity.id} $entity")
            dataSource.delete(entity)
            onEntityDeleted(entity)
            return@transaction "redirect:/admin/control/$view"
        }
        return result
    }

    @GetMapping("/purge")
    fun purge(model: Model, auth: Authentication): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (deletePermission.validate(user).not()) {
            return forbidden(model, user, "GET /$view/purge", deletePermission)
        }

        if (!deleteEnabled)
            return "redirect:/admin/control/$view"

        addListPageBasics(model, user)
        return "purge"
    }

    @PostMapping("/purge")
    fun purgeConfirmed(model: Model, auth: Authentication): String {
        val user = auth.getUser()
        if (deletePermission.validate(user).not()) {
            log.info("User '{}'#{} wanted to purge view '{}'", user.userName, user.id, view)
            throw IllegalStateException("Insufficient permissions")
        }

        if (!deleteEnabled)
            return "redirect:/admin/control/$view"

        log.info("Purging view '{}' by user '{}'#{}", view, user.userName, user.id)
        val (before, after) = countAround {
            try {
                purgeAllEntities(user)
            } catch (e: Exception) {
                auditLog.delete(user, component.component, "purge all in $view failed: ${e.message}")
                log.error("Purging failed on view '{}'", view, e)
            }
        }
        model.addAttribute("purgedCount", before - after)
        log.info("Purged {} on view '{}'", before - after, view)
        auditLog.delete(user, component.component, "purge all in $view (affected: ${before - after})")

        onEntitiesPurged()

        addListPageBasics(model, user)
        adminMenuService.addPartsForMenu(user, model)
        return "purge"
    }

    /** Counts the rows before and after [action], all inside one SERIALIZABLE transaction. */
    private fun countAround(action: () -> Unit): Pair<Long, Long> {
        var before = 0L
        var after = 0L
        transactionManager.transaction(readOnly = false, isolation = TransactionDefinition.ISOLATION_SERIALIZABLE) {
            before = dataSource.count()
            action()
            after = dataSource.count()
        }
        return before to after
    }

    private fun addListPageBasics(model: Model, user: CmschUser) {
        model.addAttribute("title", titlePlural)
        model.addAttribute("view", view)
        model.addAttribute("user", user)
    }

    private fun addResourcePageModel(model: Model, user: CmschUser) {
        addListPageBasics(model, user)
        model.addAttribute("importEnabled", importEnabled && createEnabled && createPermission.validate(user))
        model.addAttribute("exportEnabled", exportEnabled && showPermission.validate(user))
    }

    @PostMapping("/create")
    fun create(
        @ModelAttribute(binding = false) dto: T,
        model: Model,
        auth: Authentication,
        multipartRequest: MultipartRequest,
    ): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (createPermission.validate(user).not()) {
            return forbidden(model, user, "POST /$view/create", createPermission)
        }

        if (!createEnabled)
            return "redirect:/admin/control/$view"

        if (!editPermissionCheck(user, null, dto)) {
            return forbiddenByEditCheck(model, user, "POST /$view/create")
        }

        val entity = supplier.get()
        val newValues = StringBuilder("entity new value: ")
        updateEntity(descriptor, user, entity, dto, newValues, multipartRequest)
        entity.id = 0
        if (onEntityPreSave(entity, auth)) {
            auditLog.create(user, component.component, newValues.toString())
            transactionManager.transaction(readOnly = false, isolation = TransactionDefinition.ISOLATION_READ_COMMITTED) {
                dataSource.save(entity)
            }
        }
        onEntityChanged(entity)
        return "redirect:/admin/control/$view"
    }

    @PostMapping("/edit/{id}")
    fun edit(@PathVariable id: Int,
             @ModelAttribute(binding = false) dto: T,
             model: Model,
             auth: Authentication,
             multipartRequest: MultipartRequest
    ): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (editPermission.validate(user).not()) {
            return forbidden(model, user, "POST /$view/edit/$id", editPermission)
        }

        val entity = transactionManager.transaction(readOnly = true) { dataSource.findById(id) }
        if (entity.isEmpty) {
            return "redirect:/admin/control/$view/edit/$id"
        }
        val actualEntity = entity.orElseThrow()
        if (!editPermissionCheck(user, actualEntity, dto)) {
            return forbiddenByEditCheck(model, user, "POST /$view/edit/$id")
        }

        if (!editEnabled)
            return "redirect:/admin/control/$view"

        val newValues = StringBuilder("entity new value: ")
        updateEntity(descriptor, user, actualEntity, dto, newValues, multipartRequest)
        actualEntity.id = id
        if (onEntityPreSave(actualEntity, auth)) {
            auditLog.edit(user, component.component, newValues.toString())
            transactionManager.transaction(readOnly = false, isolation = TransactionDefinition.ISOLATION_SERIALIZABLE) {
                dataSource.save(actualEntity)
            }
        }
        onEntityChanged(actualEntity)
        return "redirect:/admin/control/$view"
    }

    internal fun updateEntity(
        descriptor: OverviewBuilder<T>,
        user: CmschUser,
        entity: T,
        dto: T,
        newValues: StringBuilder,
        multipartRequest: MultipartRequest
    ) =
        descriptor.getInputs().forEach {
            val (property, input) = it

            // Disabled inputs are never posted, so the DTO only holds their default value
            if (input.ignore || !input.enabled || input.minimumRole.value > user.role.value) return@forEach
            if (property !is KMutableProperty1<out Any, *>) {
                log.error("Property {} cannot be mutated for entity update {}", property.name, entity.javaClass.name)
                return@forEach
            }
            when {
                input.interpreter == InputInterpreter.INHERIT && input.type == InputType.IMAGE_URL -> {
                    val urlInputValue = property.getter.call(dto)
                    val value = multipartRequest.fileMap[property.name]
                        ?.let { file -> if (file.size > 0) file else null }
                        ?.let { file -> storageService.saveObjectWithRandomName(view, file).getOrNull() }
                        ?: urlInputValue
                    property.setter.call(entity, value)
                    newValues.appendValue(property.name, value)
                }

                (input.interpreter == InputInterpreter.INHERIT || input.interpreter == InputInterpreter.SEARCH) && input.type != InputType.IMAGE_URL -> {
                    property.setter.call(entity, property.getter.call(dto))
                    newValues.appendValue(property.name, property.getter.call(dto)?.toString()
                        ?.replace("\r", "")?.replace("\n", "") ?: "<null>")
                }

                input.interpreter == InputInterpreter.PATH -> {
                    val value = property.getter.call(dto)
                        ?.toString()
                        ?.lowercase()
                        ?.replace(" ", "-")
                        ?.replace(Regex("[^a-z0-9-.]"), "") ?: "<null>"
                    property.setter.call(entity, value)
                    newValues.appendValue(property.name, value)
                }

                input.interpreter == InputInterpreter.CUSTOM -> {
                    handleCustomInterpreter(it, newValues)
                }
            }
        }

    private fun StringBuilder.appendValue(name: String, value: Any?) {
        append(name).append("=").append(value).append(", ")
    }

    @GetMapping("/resource")
    fun resource(model: Model, auth: Authentication): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (importEnabled) {
            if (createPermission.validate(user).not()) {
                return forbidden(model, user, "GET /$view/resource", createPermission)
            }
            if (showPermission.validate(user).not()) {
                return forbidden(model, user, "GET /$view/resource", showPermission)
            }
        } else if (exportEnabled) {
            if (showPermission.validate(user).not()) {
                return forbidden(model, user, "GET /$view/resource", showPermission)
            }
        } else {
            return forbidden(model, user, "GET /$view/resource", PERMISSION_NOBODY)
        }

        addResourcePageModel(model, user)
        return "resource"
    }

    @ResponseBody
    @GetMapping("/export/csv", produces = [ MediaType.APPLICATION_OCTET_STREAM_VALUE ])
    fun export(auth: Authentication, response: HttpServletResponse): ByteArray {
        val user = auth.getUser()
        if (!exportEnabled || !showPermission.validate(user)) {
            throw IllegalStateException("Insufficient permissions")
        }
        response.setDownloadFileName("$view-export.csv")
        val overview = transactionManager.transaction(readOnly = true) { fetchOverviewForExport(user) }
        return descriptor.exportToCsv(filterOverview(user, overview).toList()).toByteArray()
    }

    @PostMapping("/import/csv")
    fun import(file: MultipartFile?, model: Model, auth: Authentication): String {
        val user = auth.getUser()
        if (!importEnabled || !createEnabled || !createPermission.validate(user) || !showPermission.validate(user)) {
            throw IllegalStateException("Insufficient permissions")
        }

        log.info("Importing into {}", view)
        val (before, after) = countAround {
            file?.inputStream?.let { stream ->
                importService.importEntities(dataSource, stream, classType)
            }
        }
        onImported()
        model.addAttribute("importedCount", after - before)
        val action = "imported $view (new entities: ${after - before})"
        auditLog.create(user, component.component, action)
        log.info(action)

        addResourcePageModel(model, user)
        adminMenuService.addPartsForMenu(user, model)
        return "resource"
    }

    @GetMapping("/entity/{entity}")
    fun redirectEntity(@PathVariable entity: String): String {
        return "redirect:/admin/control/entity/${entity}"
    }

    open fun onEntityChanged(entity: T) {
        // Overridden when notification is required
    }

    open fun onEntityDeleted(entity: T) {
        // Overridden when notification is required
    }

    open fun onEntityPreSave(entity: T, auth: Authentication): Boolean {
        // Overridden when notification is required
        return true
    }

    open fun onDetailsView(entity: CmschUser, model: Model) {
        // Overridden when notification is required
    }

    open fun onPreEdit(actualEntity: T): T {
        // Overridden when notification is required
        return actualEntity
    }

    open fun onImported() {
        // Overridden when notification is required
    }

    open fun filterOverview(user: CmschUser, rows: Iterable<T>): Iterable<T> {
        return rows
    }

    open fun editPermissionCheck(user: CmschUser, oldEntity: T?, newEntity: T?): Boolean {
        return true
    }

    open fun purgeAllEntities(user: CmschUser) {
        dataSource.deleteAll()
    }

    open fun fetchOverview(user: CmschUser): Iterable<T> {
        return dataSource.findAll()
    }

    open fun fetchOverviewForExport(user: CmschUser): Iterable<T> {
        return dataSource.findAll()
    }

    open fun handleCustomInterpreter(it: Pair<KProperty1<out Any, *>, GenerateInput>, newValues: StringBuilder) {
        TODO("Custom interpreter was found but handleCustomInterpreter() was not overridden")
    }

    open fun onEntitiesPurged() {
        // Overridden when notification is required
    }

}
