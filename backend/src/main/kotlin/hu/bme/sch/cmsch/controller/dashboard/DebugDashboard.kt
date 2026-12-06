package hu.bme.sch.cmsch.controller.dashboard

import hu.bme.sch.cmsch.admin.dashboard.DashboardComponent
import hu.bme.sch.cmsch.admin.dashboard.DashboardPage
import hu.bme.sch.cmsch.admin.dashboard.DashboardPermissionCard
import hu.bme.sch.cmsch.admin.dashboard.DashboardTableCard
import hu.bme.sch.cmsch.component.app.ApplicationComponent
import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.service.AdminMenuService
import hu.bme.sch.cmsch.service.AuditLogService
import hu.bme.sch.cmsch.service.ImplicitPermissions
import hu.bme.sch.cmsch.util.getUser
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseBody

@Controller
@RequestMapping("/admin/control/debug-dashboard")
class DebugDashboard(
    adminMenuService: AdminMenuService,
    applicationComponent: ApplicationComponent,
    auditLogService: AuditLogService,
    private val transactionManager: PlatformTransactionManager,
) : DashboardPage(
    "debug-dashboard",
    "Debug Dashboard",
    "Dolgok kipróbálására készített dashboard",
    false,
    adminMenuService,
    applicationComponent,
    auditLogService,
    ImplicitPermissions.PERMISSION_SUPERUSER_ONLY,
    ApplicationComponent.DEVELOPER_CATEGORY,
    "bug_report",
    100
) {

    private val log = LoggerFactory.getLogger(javaClass)

    private val permissionCard = DashboardPermissionCard(
        3,
        permission = showPermission.permissionString,
        description = "Ez a jog szükséges ennek az oldalnak az olvasásához.",
        wide = false
    )

    override fun getComponents(user: CmschUser, requestParams: Map<String, String>): List<DashboardComponent> {
        return listOf(
            permissionCard,
            getTable(),
        )
    }

    private fun getTable() = DashboardTableCard(
        0,
        "Card",
        "",
        listOf("Col", "Col"),
        listOf(
            listOf("", "")
        ),
        false,
        exportable = false
    )

    @ResponseBody
    @GetMapping("/headers")
    fun fetchHeaders(httpServletRequest: HttpServletRequest, auth: Authentication): ResponseEntity<String> {
        val user = auth.getUser()
        if (showPermission.validate(user).not()) {
            auditLog.admin403(user, component.component, "GET /$view/headers", showPermission.permissionString)
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("403")
        }

        for (headerName in httpServletRequest.headerNames) {
            val value = if (isSensitiveHeader(headerName)) "***" else httpServletRequest.getHeader(headerName)
            log.debug("{} to {}", headerName, value)
        }
        return ResponseEntity.ok("ok")
    }

    companion object {
        private val MASKED_HEADERS = setOf("cookie", "set-cookie")
        private val MASKED_HEADER_PARTS = listOf("token", "key", "secret", "auth")

        /** Credentials such as cookies, `authorization`, `x-cmsch-service-account-key` or CSRF tokens are not logged. */
        internal fun isSensitiveHeader(headerName: String): Boolean {
            val name = headerName.lowercase()
            return name in MASKED_HEADERS || MASKED_HEADER_PARTS.any { it in name }
        }
    }

}