package hu.bme.sch.cmsch.component.form

import tools.jackson.core.type.TypeReference
import tools.jackson.dataformat.csv.CsvMapper
import hu.bme.sch.cmsch.controller.admin.ControlAction
import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.TwoDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.extending.FormSubmissionListener
import hu.bme.sch.cmsch.repository.ManualRepository
import hu.bme.sch.cmsch.service.*
import hu.bme.sch.cmsch.util.getUser
import hu.bme.sch.cmsch.util.setDownloadFileName
import jakarta.servlet.http.HttpServletResponse
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.http.MediaType
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseBody
import java.util.Date

@Controller
@RequestMapping("/admin/control/signup-responses")
@ConditionalOnBean(FormComponent::class)
class ResponsesController(
    responseRepository: ResponseRepository,
    private val formRepository: FormRepository,
    private val formService: FormService,
    component: FormComponent,
    services: EntityPageServices,
    private val listeners: List<FormSubmissionListener>,
    private val clock: TimeService,
) : TwoDeepEntityPage<FormVirtualEntity, ResponseEntity>(
    "signup-responses",
    FormVirtualEntity::class,
    ResponseEntity::class, ::ResponseEntity,
    "Kitöltés", "Kitöltések",
    "Kitöltések formonként csoportosítva",

    services,
    object : ManualRepository<FormVirtualEntity, Int>() {
        override fun findAll(): MutableIterable<FormVirtualEntity> {
            return formService.getAllResponses()
                .groupBy { it.formId }
                .map { it.value }
                .filter { it.isNotEmpty() }
                .mapNotNull { responses ->
                    formRepository.findById(responses[0].formId)
                        .map { form ->
                            FormVirtualEntity(
                                form.id,
                                form.name,
                                form.submissionLimit,
                                responses.size,
                                responses.count { it.accepted },
                                responses.count { it.rejected },
                                responses.count { it.detailsValidated },
                            )
                        }.orElse(null)
                }.toMutableList()
        }

    },
    responseRepository,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_FORM_RESULTS,
    createPermission = ImplicitPermissions.PERMISSION_NOBODY,
    editPermission =   StaffPermissions.PERMISSION_EDIT_FORM_RESULTS,
    deletePermission = StaffPermissions.PERMISSION_DELETE_FORM_RESULTS,

    editEnabled   = true,
    deleteEnabled = true,
    importEnabled = false,
    exportEnabled = false,

    adminMenuIcon = "inbox",
    adminMenuPriority = 2,

    outerControlActions = mutableListOf(
        ControlAction(
            "Json Export",
            "export/json/{id}",
            "data_object",
            StaffPermissions.PERMISSION_SHOW_FORM_RESULTS,
            10,
            true,
            "Exportálás JSON fájlba"
        ),
        ControlAction(
            "CSV Export",
            "export/csv/{id}",
            "save",
            StaffPermissions.PERMISSION_SHOW_FORM_RESULTS,
            20,
            true,
            "Exportálás CSV fájlba"
        )
    ),
    innerSearchSettings = calculateSearchSettings<ResponseEntity>(false),
) {

    private val exportPermission = StaffPermissions.PERMISSION_EDIT_FORM_RESULTS

    override fun fetchSublist(id: Int): Iterable<ResponseEntity> {
        return formService.getResponsesById(id)
    }

    @ResponseBody
    @GetMapping(value = ["/export/csv/{id}"], produces = [MediaType.APPLICATION_OCTET_STREAM_VALUE])
    fun exportCsv(@PathVariable id: Int, response: HttpServletResponse, auth: Authentication): String {
        val user = auth.getUser()
        if (exportPermission.validate(user).not()) {
            return "403"
        }

        val objReader = objectMapper.readerFor(object : TypeReference<Map<String, Any>>() {})
        val responses = formService.getResponsesById(id)
        val submissions = responses.map { objReader.readValue<Map<String, Any>>(it.submission) }

        // Align values by key: responses can have different key sets or orders (form edited after opening, master fill)
        val formFields = formService.getForm(id)?.let { form ->
            try {
                objectMapper.readerFor(object : TypeReference<List<FormElement>>() {})
                    .readValue<List<FormElement>>(form.formJson)
                    .filter { it.type.persist }
                    .map { it.fieldName }
            } catch (e: Exception) {
                listOf()
            }
        } ?: listOf()
        val columns = LinkedHashSet(formFields)
        submissions.forEach { columns.addAll(it.keys) }

        val submissionData = responses.map { listOf(
            it.submitterGroupId?:"", it.submitterGroupName, it.submitterUserId?:"", it.submitterUserName,
            Date(creationDateMillis(it.creationDate)).toString(), it.accepted, it.rejected
        ) }
        val entries = submissionData.zip(submissions) { a, b -> a + columns.map { column -> b[column] ?: "" } }

        val header = listOf("submitterGroupId", "submitterGroupName", "submitterUserId", "submitterUserName",
            "creationDate", "accepted", "rejected") + columns

        val result = CsvMapper().writeValueAsString(listOf(header) + entries)
        response.setDownloadFileName("form-${id}-responses.csv")
        return result
    }

    @ResponseBody
    @GetMapping(value = ["/export/json/{id}"], produces = [MediaType.APPLICATION_OCTET_STREAM_VALUE])
    fun exportJson(@PathVariable id: Int, response: HttpServletResponse, auth: Authentication): String {
        val user = auth.getUser()
        if (exportPermission.validate(user).not()) {
            return "403"
        }

        val objReader = objectMapper.readerFor(object : TypeReference<Map<String, Any?>>() {})
        val entries = formService.getResponsesById(id)
            .map {
                mapOf(
                    "submitterGroupId" to it.submitterGroupId,
                    "submitterGroupName" to it.submitterGroupName,
                    "submitterUserId" to it.submitterUserId,
                    "submitterUserName" to it.submitterUserName,
                    "creationDate" to it.creationDate,
                    "submission" to objReader.readValue<Map<String, Any?>>(it.submission),
                )
            }

        response.setDownloadFileName("form-${id}-responses.json")
        return objectMapper.writeValueAsString(entries)
    }

    override fun onEntityPreSave(entity: ResponseEntity, auth: Authentication): Boolean {
        val now = clock.getTimeInSeconds()
        if (entity.accepted && entity.acceptedAt == 0L)
            entity.acceptedAt = now
        if (entity.detailsValidated && entity.detailsValidatedAt == 0L)
            entity.detailsValidatedAt = now
        return true
    }

    override fun onEntityChanged(entity: ResponseEntity) {
        val form = formService.getForm(entity.formId) ?: return
        listeners.forEach { it.onFormUpdated(null, form, entity) }
    }

    override fun onEntityDeleted(entity: ResponseEntity) {
        listeners.forEach { it.onResponseDeleted(entity) }
    }

    override fun onEntitiesPurged() {
        listeners.forEach { it.onResponsesPurged() }
    }

    // creationDate is stored in seconds, but the master fill dashboard used to store milliseconds (C25).
    // Values above 1e11 (year ~5138 in seconds, 1973 in milliseconds) can only be such legacy millisecond rows.
    private fun creationDateMillis(creationDate: Long): Long =
        if (creationDate > 100_000_000_000L) creationDate else creationDate * 1000

}
