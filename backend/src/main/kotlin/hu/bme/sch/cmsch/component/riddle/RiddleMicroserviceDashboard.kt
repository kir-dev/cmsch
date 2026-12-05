package hu.bme.sch.cmsch.component.riddle

import hu.bme.sch.cmsch.admin.dashboard.DashboardComponent
import hu.bme.sch.cmsch.admin.dashboard.DashboardFormCard
import hu.bme.sch.cmsch.admin.dashboard.DashboardPage
import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.config.StartupPropertyConfig
import hu.bme.sch.cmsch.service.AdminMenuService
import hu.bme.sch.cmsch.service.AuditLogService
import hu.bme.sch.cmsch.service.ControlPermissions
import hu.bme.sch.cmsch.util.getUser
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.WebClientException

@Controller
@RequestMapping("/admin/control/riddle-ms")
@ConditionalOnBean(RiddleComponent::class)
class RiddleMicroserviceDashboard(
    adminMenuService: AdminMenuService,
    private val riddleComponent: RiddleComponent,
    private val auditLogService: AuditLogService,
    private val startupPropertyConfig: StartupPropertyConfig,
) : DashboardPage(
    "riddle-ms",
    "Riddle MS dashboard",
    "Riddle microservice konfigurációs panel",
    false,
    adminMenuService,
    riddleComponent,
    auditLogService,
    ControlPermissions.PERMISSION_CONTROL_RIDDLE,
    adminMenuCategory = null,
    adminMenuIcon = "tune",
    adminMenuPriority = 5,
    ignoreFromMenu = !startupPropertyConfig.riddleMicroserviceEnabled
) {

    private val log = LoggerFactory.getLogger(javaClass)

    private val permissionCard = permissionCard()

    /** A remote command of the riddle node: its form card and the POST endpoint it calls. */
    private data class MsAction(
        val path: String,
        val card: Int,
        val title: String,
        val text: String,
        val caption: String,
        val icon: String = "start",
    )

    // Listed in the order the cards are shown
    private val msActions = listOf(
        MsAction("ping", 7, "Ping", "Kapcsolat tesztelése", "PING", "network_ping"),
        MsAction("reload-riddle-and-category-cache", 3, "Riddle és kategória cache újratöltése",
            "Riddle és Riddle kategória cache frissítése a riddle nodeon", "Frissítés"),
        MsAction("reload-all", 4, "Teljes cache ürítése",
            "A teljes riddle cache frissítése a riddle nodeon. Ettől lehet, hogy adatvesztés fog történni!", "Újratöltés"),
        MsAction("save-all", 5, "Minden adat lementése", "A riddle cache lementése a riddle nodeon", "Minden mentése"),
        MsAction("force-unlock-everything", 6, "Komponens config újratöltése", "Az összes lock felengedése", "Felengedés"),
    )

    override fun getComponents(user: CmschUser, requestParams: Map<String, String>): List<DashboardComponent> {
        return listOf(permissionCard) + msActions.map { it.formCard() }
    }

    private fun MsAction.formCard() = DashboardFormCard(
        card,
        false,
        title,
        text,
        listOf(),
        buttonCaption = caption,
        buttonIcon = icon,
        action = path,
        method = "post"
    )

    // One literal path per entry of msActions, so every action keeps its own route
    @PostMapping("/reload-riddle-and-category-cache", "/reload-all", "/save-all", "/force-unlock-everything", "/ping")
    fun actionPost(auth: Authentication, request: HttpServletRequest): String {
        val user = auth.getUser()
        showPermission.requireFor(user)

        val action = msActions.first { it.path == request.requestURI.substringAfterLast('/') }
        val status = sendRequest(action.path, user)

        return "redirect:/admin/control/riddle-ms?card=${action.card}&message=$status"
    }

    private fun sendRequest(path: String, user: CmschUser?): String {
        val client = WebClient.builder()
            .baseUrl(riddleComponent.microserviceNodeBaseUrl)
            .defaultHeaders { header -> header.add("token", startupPropertyConfig.managementToken) }
            .build()

        val request = client.method(HttpMethod.POST)
            .uri("${riddleComponent.microserviceNodeBaseUrl}/remote-api/riddle/${path}")
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)

        return retrieve(request, path, user)
    }

    private fun retrieve(
        request: WebClient.RequestHeadersSpec<*>,
        to: String,
        responsible: CmschUser?
    ): String {
        try {
            val response = request.retrieve().toEntity(String::class.java).block()?.body ?: "NO_ANSWER"

            val action = "Remote command sent to:$to response:$response"
            log.info(action)
            if (responsible != null) {
                auditLogService.fine(responsible, "riddle", action)
            } else {
                auditLogService.system("riddle", action)
            }
            return response
        } catch (e: WebClientException) {
            val action = "Remote command failed to send to:$to e:${e.message}"
            log.error(action)
            if (responsible != null) {
                auditLogService.error(responsible, "riddle", action)
            } else {
                auditLogService.system("riddle", action)
            }
        }
        return "ERROR_SEE_LOG"
    }

}
