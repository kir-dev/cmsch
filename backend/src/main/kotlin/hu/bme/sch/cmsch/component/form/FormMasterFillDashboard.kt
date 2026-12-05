package hu.bme.sch.cmsch.component.form

import hu.bme.sch.cmsch.admin.dashboard.formElement
import tools.jackson.core.JacksonException
import tools.jackson.core.type.TypeReference
import tools.jackson.module.kotlin.jacksonObjectMapper
import hu.bme.sch.cmsch.admin.dashboard.*
import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.extending.FormSubmissionListener
import hu.bme.sch.cmsch.service.AdminMenuService
import hu.bme.sch.cmsch.service.AuditLogService
import hu.bme.sch.cmsch.service.StaffPermissions
import hu.bme.sch.cmsch.service.TimeService
import hu.bme.sch.cmsch.util.getUser
import hu.bme.sch.cmsch.util.transaction
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.*
import kotlin.jvm.optionals.getOrNull

const val FORM_MASTER_FILL = "form-master-fill"

private val BACKEND_ONLY_TYPES = setOf(
    FormElementType.FILE, FormElementType.HISTORY_VIEW, FormElementType.LINK_VIEW, FormElementType.IMAGE_VIEW,
    FormElementType.HTML_INFO_BOX, FormElementType.SEARCHABLE_SELECT, FormElementType.CUSTOM_BACKEND_ONLY,
    FormElementType.SELECTED_TEXT,
)

private const val FORM_NOT_FOUND_MESSAGE = "Űrlap nem található!"
private const val OWNER_ID_FIELD = "__ownerId"
private const val OWNER_NAME_FIELD = "__ownerName"
private const val OWNER_EMAIL_FIELD = "__ownerEmail"

@Controller
@RequestMapping("/admin/control/$FORM_MASTER_FILL")
@ConditionalOnBean(FormComponent::class)
class FormMasterFillDashboard(
    private val adminMenuService: AdminMenuService,
    applicationComponent: FormComponent,
    auditLogService: AuditLogService,
    private val platformTransactionManager: PlatformTransactionManager,
    private val formRepository: FormRepository,
    private val responseRepository: ResponseRepository,
    private val listeners: MutableList<out FormSubmissionListener>,
    private val timeService: TimeService,
) : DashboardPage(
    view = FORM_MASTER_FILL,
    title = "Űrlap kitöltése",
    description = "Ezzel a menüvel ki lehet tölteni bárki nevében árlapokat. Hasznos akkor, hogyha valamit úgy kell felvenni, hogy az ellenőrézsek ne fussanak le rajta.",
    wide = false,
    adminMenuService = adminMenuService,
    component = applicationComponent,
    auditLog = auditLogService,

    adminMenuCategory = "",
    showPermission = StaffPermissions.PERMISSION_EDIT_FORM,
    adminMenuIcon = "edit_note",
    adminMenuPriority = 1
) {

    private val permissionCard = permissionCard()

    private val formNotFound = DashboardCard(
        id = 2,
        wide = wide,
        title = "Űrlap nem található!",
        description = "",
        content = listOf("Ha egy menüből jutottál ide, jelezd a fejlesztőknek!")
    )

    private val objectMapper = jacksonObjectMapper()
    private val formStructReader = objectMapper.readerFor(object : TypeReference<List<FormElement>>() {})

    override fun getComponents(user: CmschUser, requestParams: Map<String, String>): List<DashboardComponent> {
        return listOf(
            permissionCard,
            formNotFound
        )
    }

    @GetMapping("/form/{formId}")
    fun viewForm(
        model: Model,
        auth: Authentication,
        @RequestParam requestParams: Map<String, String>,
        @PathVariable formId: Int
    ): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (showPermission.validate(user).not()) {
            return forbidden(model, user, "GET /$view/form/$formId", showPermission)
        }

        return renderDashboard(model, user, getFormComponents(user, requestParams, formId), requestParams)
    }

    fun getFormComponents(user: CmschUser, requestParams: Map<String, String>, formId: Int): List<DashboardComponent> {
        return listOf(
            permissionCard,
            getForm(formId)
        )
    }

    private fun getForm(formId: Int): DashboardComponent {
        val form = platformTransactionManager.transaction(readOnly = true) { formRepository.findById(formId).getOrNull() }
            ?: return formNotFound

        val elements = try {
            formStructReader.readValue<List<FormElement>>(form.formJson)
        } catch (e: JacksonException) {
            listOf()
        }.map { element ->
            // Backend-only types (raw HTML, links, images, ...) must not render staff-written values on the admin page
            if (!element.type.rendersOnServerSide || element.type in BACKEND_ONLY_TYPES) {
                element.type = FormElementType.TEXT
            }
            element
        }

        val formElements = mutableListOf<FormElement>()
        formElements.addAll(listOf(
            formElement(
                OWNER_ID_FIELD, "Tulajdonos ID-je", FormElementType.TEXT,
                note = if (form.ownerIsGroup) "Csoport ID-je (opcionális)" else "Felhasználó ID-je (opcionális)",
            ),
            formElement(
                OWNER_NAME_FIELD, "Tulajdonos neve", FormElementType.TEXT,
                note = if (form.ownerIsGroup) "Csoport neve (opcionális)" else "Felhasználó neve (opcionális)",
            ),
        ))
        if (!form.ownerIsGroup) {
            formElements.add(formElement(
                OWNER_EMAIL_FIELD, "Felhasználó email címe", FormElementType.TEXT,
                note = "(opcionális)",
            ))
        }
        formElements.addAll(elements)

        return DashboardFormCard(
            id = 2,
            wide = false,
            title = form.name,
            description = "",
            content = formElements,
            buttonCaption = "Beküldés",
            buttonIcon = "send",
            action = "form/${formId}/send",
            method = "post"
        )
    }

    @PostMapping("/form/{formId}/send")
    fun upgradeCsv(
        auth: Authentication,
        @RequestParam allRequestParams: Map<String, String>,
        @PathVariable formId: Int
    ): String {
        val user = auth.getUser()
        showPermission.requireFor(user)

        val error = platformTransactionManager.transaction(readOnly = false) {
            val form = formRepository.findById(formId).getOrNull()
                ?: return@transaction FORM_NOT_FOUND_MESSAGE
            val formStruct = objectMapper.readerFor(object : TypeReference<List<FormElement>>() {})
                .readValue<List<FormElement>>(form.formJson)

            // The owner can have only one response, otherwise their form page fails
            val ownerId = allRequestParams[OWNER_ID_FIELD]?.toIntOrNull()
            if (ownerId != null) {
                val alreadyFilled = if (form.ownerIsGroup)
                    responseRepository.countTop1ByFormIdAndSubmitterGroupId(form.id, ownerId) > 0
                else
                    responseRepository.countTop1ByFormIdAndSubmitterUserId(form.id, ownerId) > 0
                if (alreadyFilled)
                    return@transaction "A tulajdonosnak már van kitöltése ehhez az űrlaphoz, azt szerkeszd!"
            }

            val submission = mutableMapOf<String, String>()

            for (field in formStruct) {
                if (!field.type.persist)
                    continue

                var value = allRequestParams[field.fieldName] ?: ""

                if (field.type == FormElementType.CHECKBOX) {
                    value = (value.equals("on", ignoreCase = true)).toString()
                } else if (field.type == FormElementType.MULTI_CHECKBOX) {
                    value = objectMapper.writeValueAsString(parseFormOptions(value))
                }

                submission[field.fieldName] = value
            }

            val responseEntity = ResponseEntity(
                submitterUserId = if (form.ownerIsGroup) null else allRequestParams[OWNER_ID_FIELD]?.toIntOrNull(),
                submitterUserName = if (form.ownerIsGroup) "" else (allRequestParams[OWNER_NAME_FIELD] ?: ""),
                submitterGroupId = if (form.ownerIsGroup) allRequestParams[OWNER_ID_FIELD]?.toIntOrNull() else null,
                submitterGroupName = if (form.ownerIsGroup) (allRequestParams[OWNER_NAME_FIELD] ?: "") else "",
                formId = form.id,
                creationDate = timeService.getTimeInSeconds(),
                accepted = false,
                rejected = false,
                email = allRequestParams[OWNER_EMAIL_FIELD] ?: "",
                submission = objectMapper.writeValueAsString(submission),
                line = (responseRepository.findTop1ByFormIdOrderByLineDesc(form.id).firstOrNull()?.line ?: 0) + 1
            )

            responseRepository.save(responseEntity)
            listeners.forEach { it.onFormSubmitted(user, form, responseEntity) }
            null
        }
        if (error == FORM_NOT_FOUND_MESSAGE)
            return dashboardPage(FORM_MASTER_FILL, -1, error)
        if (error != null)
            return dashboardPage("$FORM_MASTER_FILL/form/$formId", 2, error)

        return dashboardPage("$FORM_MASTER_FILL/form/$formId", 2, "Beküldés sikeres!")
    }

}
