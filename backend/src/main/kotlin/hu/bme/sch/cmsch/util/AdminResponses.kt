package hu.bme.sch.cmsch.util

import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.service.AdminMenuService
import hu.bme.sch.cmsch.service.AuditLogService
import jakarta.servlet.http.HttpServletResponse
import org.springframework.ui.Model

const val EDIT_PERMISSION_CHECK_AUDIT = "editPermissionCheck() validation"

/**
 * Renders the admin403 page and writes the UNAUTH audit entry. Returns the view name.
 *
 * @param component the component name written into the audit row
 * @param endpoint the endpoint written into the audit row, verbatim
 * @param auditPermission the permission written into the audit row
 * @param shownPermission the permission shown on the page; `null` leaves the "permission" attribute unset
 */
fun permissionDenied(
    model: Model,
    user: CmschUser,
    adminMenuService: AdminMenuService,
    auditLog: AuditLogService,
    component: String,
    endpoint: String,
    auditPermission: String,
    shownPermission: String? = auditPermission,
): String {
    adminMenuService.addPartsForMenu(user, model)
    if (shownPermission != null)
        model.addAttribute("permission", shownPermission)
    model.addAttribute("user", user)
    auditLog.admin403(user, component, endpoint, auditPermission)
    return "admin403"
}

/**
 * Sets the Content-Disposition header that makes the browser save the response as [fileName]. The name is quoted,
 * except with [quoted] = false, which two endpoints still use.
 */
fun HttpServletResponse.setDownloadFileName(fileName: String, quoted: Boolean = true) =
    setHeader("Content-Disposition", if (quoted) "attachment; filename=\"$fileName\"" else "attachment; filename=$fileName")
