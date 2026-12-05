package hu.bme.sch.cmsch.component.script

import hu.bme.sch.cmsch.admin.dashboard.DashboardComponent
import hu.bme.sch.cmsch.admin.dashboard.DashboardFormCard
import hu.bme.sch.cmsch.admin.dashboard.DashboardPage
import hu.bme.sch.cmsch.admin.dashboard.formElement
import hu.bme.sch.cmsch.component.form.FormElementType
import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.repository.UserRepository
import hu.bme.sch.cmsch.service.AdminMenuService
import hu.bme.sch.cmsch.service.AuditLogService
import hu.bme.sch.cmsch.service.StaffPermissions
import hu.bme.sch.cmsch.service.UserService
import hu.bme.sch.cmsch.util.getUser
import hu.bme.sch.cmsch.util.getUserEntityFromDatabase
import hu.bme.sch.cmsch.util.transaction
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import kotlin.jvm.optionals.getOrNull

@Controller
@RequestMapping("/admin/control/script-execute")
@ConditionalOnBean(ScriptComponent::class)
class ScriptRunnerDashboard(
    private val adminMenuService: AdminMenuService,
    scriptComponent: ScriptComponent,
    private val auditLogService: AuditLogService,
    private val userRepository: UserRepository,
    private val scriptRepository: ScriptRepository,
    private val scriptService: ScriptService,
    private val platformTransactionManager: PlatformTransactionManager,
    private val userService: UserService
) : DashboardPage(
    "script-execute",
    "Script futtatása",
    "",
    false,
    adminMenuService,
    scriptComponent,
    auditLogService,
    StaffPermissions.PERMISSION_EXECUTE_SCRIPTS,
    adminMenuCategory = null,
    ignoreFromMenu = true
) {

    private val log = LoggerFactory.getLogger(javaClass)

    override fun getComponents(user: CmschUser, requestParams: Map<String, String>): List<DashboardComponent> {
        return listOf()
    }

    @GetMapping("/{scriptId}")
    fun viewScript(model: Model, @PathVariable scriptId: Int, auth: Authentication, @RequestParam requestParams: Map<String, String>): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (showPermission.validate(user).not()) {
            return forbidden(model, user, "GET /$view/$scriptId", showPermission)
        }

        val scriptEntity = platformTransactionManager.transaction(readOnly = true) {
            scriptRepository.findById(scriptId).getOrNull()
                ?: throw IllegalStateException("No script found")
        }

        return renderDashboard(
            model, user, listOf(getExecuteCard(scriptEntity)),
            requestParams.getOrDefault("card", "-1").toIntOrNull(),
            requestParams.getOrDefault("message", "")
        )
    }

    fun getExecuteCard(script: ScriptEntity): DashboardFormCard {
        val content = mutableListOf(
            formElement(
                "_name", "Script neve", FormElementType.INFO_BOX,
                note = script.name,
                required = true,
            ),
            formElement(
                "_description", "Leírás", FormElementType.INFO_BOX,
                note = script.description,
                required = true,
            ),
        )

        if (!script.entities.isEmpty()) {
            if (script.entities.trim() == "*") {
                content.add(formElement(
                    "_entities", "Használt adatbázis entitások", FormElementType.WARNING_BOX,
                    values = "Az összes",
                    required = true,
                ))
            } else {
                content.add(formElement(
                    "_entities", "Használt adatbázis entitások", FormElementType.INFO_BOX,
                    note = script.entities,
                    required = true,
                ))
            }
        }

        if (!script.readOnly) {
            content.add(formElement(
                "_notReadOnly", "FIGYELEM", FormElementType.WARNING_BOX,
                values = "Ez a script képes az adatbázis és beállítások módosítására!",
                required = true,
            ))
        }

        return DashboardFormCard(
            2,
            false,
            "Script futtatása",
            "",
            content,
            buttonCaption = if (script.readOnly) "Futtatás" else "Futtatás (módosító)",
            buttonIcon = "play_arrow",
            action = "${script.id}/execute",
            method = "post"
        )
    }

    @PostMapping("/{scriptId}/execute")
    fun sendTemplate(auth: Authentication, @PathVariable scriptId: Int, @RequestParam allRequestParams: Map<String, String>): String {
        val user = auth.getUserEntityFromDatabase(userService)
        showPermission.requireFor(user)

        val scriptEntity = platformTransactionManager.transaction(readOnly = true) {
            scriptRepository.findById(scriptId).getOrNull()
                ?: throw IllegalStateException("No script found")
        }

        val logMessage = "User executing script $scriptId: ${scriptEntity.name}"
        auditLogService.fine(user, "script", logMessage)
        log.info(logMessage)

        val result = scriptService.executeScript(user, scriptEntity)

        return "redirect:/admin/control/script-logs/${result.first}"
    }

}
