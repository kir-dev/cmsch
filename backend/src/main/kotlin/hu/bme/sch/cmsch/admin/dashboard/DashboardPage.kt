package hu.bme.sch.cmsch.admin.dashboard

import hu.bme.sch.cmsch.admin.neutralizeCsvFormula
import tools.jackson.dataformat.csv.CsvMapper
import tools.jackson.dataformat.csv.CsvSchema
import hu.bme.sch.cmsch.component.ComponentBase
import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.service.AdminMenuEntry
import hu.bme.sch.cmsch.service.AdminMenuService
import hu.bme.sch.cmsch.service.AuditLogService
import hu.bme.sch.cmsch.service.PermissionValidator
import hu.bme.sch.cmsch.util.getUser
import hu.bme.sch.cmsch.util.permissionDenied
import hu.bme.sch.cmsch.util.urlEncode
import hu.bme.sch.cmsch.util.setDownloadFileName
import jakarta.annotation.PostConstruct
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.MediaType
import org.springframework.security.core.Authentication
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseBody
import java.io.ByteArrayOutputStream

abstract class DashboardPage(
    var view: String,
    var title: String,
    var description: String,
    var wide: Boolean,

    private var adminMenuService: AdminMenuService,
    var component: ComponentBase,
    var auditLog: AuditLogService,

    var showPermission: PermissionValidator,

    private var adminMenuCategory: String? = null,
    private var adminMenuIcon: String = "check_box_outline_blank",
    private var adminMenuPriority: Int = 1,
    private var ignoreFromMenu: Boolean = false
) {

    abstract fun getComponents(user: CmschUser, requestParams: Map<String, String>): List<DashboardComponent>

    @PostConstruct
    fun init() {
        val category = adminMenuCategory ?: component.javaClass.simpleName
        if (!ignoreFromMenu) {
            adminMenuService.registerEntry(
                category, AdminMenuEntry(
                    title,
                    adminMenuIcon,
                    "/admin/control/$view",
                    adminMenuPriority,
                    showPermission
                )
            )
        }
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

    @GetMapping("")
    fun view(model: Model, auth: Authentication, @RequestParam requestParams: Map<String, String>): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (showPermission.validate(user).not()) {
            return forbidden(model, user, "GET /$view", showPermission)
        }

        return renderDashboard(model, user, getComponents(user, requestParams), requestParams)
    }

    /**
     * Renders the dashboard template with the `card` and `message` request parameters (defaults -1 and ""); a
     * non-numeric card leaves that attribute out of the model.
     */
    protected fun renderDashboard(
        model: Model,
        user: CmschUser,
        components: List<DashboardComponent>,
        requestParams: Map<String, String>,
    ): String = renderDashboardPage(
        model, user, title, description, view, wide, components,
        requestParams.getOrDefault("card", "-1").toIntOrNull(),
        requestParams.getOrDefault("message", "")
    )

    /** The permission card for [showPermission]. */
    protected fun permissionCard(
        id: Int = 1,
        description: String = DashboardPermissionCard.READ_DESCRIPTION,
        wide: Boolean = this.wide,
    ) = DashboardPermissionCard.forPermission(showPermission, id, description, wide)

    @ResponseBody
    @GetMapping("/export/{id}", produces = [ MediaType.APPLICATION_OCTET_STREAM_VALUE ])
    fun export(
        auth: Authentication,
        response: HttpServletResponse,
        @PathVariable id: Int,
        @RequestParam requestParams: Map<String, String>
    ): ByteArray {
        val user = auth.getUser()
        showPermission.requireFor(user)

        val components = getComponents(user, requestParams)
        val exportable = components.firstOrNull { it.id == id }
        // A missing or non-exportable card gives an empty 200 response
        return when {
            exportable is DashboardTableCard && exportable.exportable ->
                writeCsv(response, exportable.header, exportable.content, exportable.fileName())

            exportable is DashboardStatusTableCard && exportable.exportable ->
                writeCsv(response, exportable.header + "icon",
                    exportable.content.map { it.row + it.status.icon }, exportable.fileName())

            else -> ByteArray(0)
        }
    }

    private fun writeCsv(response: HttpServletResponse, header: List<String>, rows: List<List<Any>>, fileName: String): ByteArray {
        val csvSchemaBuilder = CsvSchema.builder()
            .setUseHeader(true)
            .setReorderColumns(true)
        header.forEach { csvSchemaBuilder.addColumn(it) }
        val csvSchema = csvSchemaBuilder.build()
            .withQuoteChar('"')
            .withEscapeChar('\\')
            .withColumnSeparator(',')

        val outputStream = ByteArrayOutputStream()
        CsvMapper().writerFor(List::class.java)
            .with(csvSchema)
            .writeValue(outputStream, rows.map { row -> row.map { if (it is String) neutralizeCsvFormula(it) else it } })

        response.setDownloadFileName("$fileName.csv")
        return outputStream.toByteArray()
    }

    companion object {
        fun dashboardPage(view: String, card: Int = -1, message: String? = null): String {
            val anchor = if (card >= 0) "#${card}" else ""
            return if (message == null) {
                "redirect:/admin/control/$view$anchor"
            } else {
                "redirect:/admin/control/$view?card=$card&message=${message.urlEncode()}${anchor}"
            }
        }
    }

}

/**
 * Fills the dashboard template's model and returns the view name; a null [card] leaves that attribute out of the
 * model. For dashboards rendered outside a [DashboardPage].
 */
internal fun renderDashboardPage(
    model: Model,
    user: CmschUser,
    title: String,
    description: String,
    view: String,
    wide: Boolean,
    components: List<DashboardComponent>,
    card: Int?,
    message: String,
): String {
    model.addAttribute("title", title)
    model.addAttribute("description", description)
    model.addAttribute("view", view)
    model.addAttribute("wide", wide)
    model.addAttribute("components", components)
    model.addAttribute("user", user)
    if (card != null)
        model.addAttribute("card", card)
    model.addAttribute("message", message)

    return "dashboard"
}
