package hu.bme.sch.cmsch.controller.admin

import hu.bme.sch.cmsch.admin.OverviewBuilder
import hu.bme.sch.cmsch.component.app.ApplicationComponent
import hu.bme.sch.cmsch.dto.virtual.FileVirtualEntity
import hu.bme.sch.cmsch.service.*
import hu.bme.sch.cmsch.util.getUser
import hu.bme.sch.cmsch.util.permissionDenied
import hu.bme.sch.cmsch.util.urlDecode
import jakarta.annotation.PostConstruct
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.servlet.HandlerMapping
import org.springframework.web.server.ResponseStatusException


@Controller
@RequestMapping("/admin/control/files")
class FilesByViewController(
    private val adminMenuService: AdminMenuService,
    private val auditLog: AuditLogService,
    private val storageService: StorageService
) {

    private val view = "files"
    private val titleSingular = "Fájl"
    private val titlePlural = "Fájlok"
    private val description = "Fájlok kategóriánként csoportosítva"
    private val showPermission = ControlPermissions.PERMISSION_SHOW_FILES
    private val deletePermission = ControlPermissions.PERMISSION_DELETE_FILES

    private val submittedDescriptor = OverviewBuilder(FileVirtualEntity::class)

    private val controlActions: MutableList<ControlAction> = mutableListOf()

    @PostConstruct
    fun init() {
        adminMenuService.registerEntry(
            ApplicationComponent.CONTENT_CATEGORY, AdminMenuEntry(
                titlePlural,
                "folder",
                "/admin/control/$view",
                1,
                showPermission
            )
        )

        controlActions.add(
            ControlAction(
                "Megnyitás",
                "view/{id}",
                "double_arrow",
                showPermission,
                100,
                usageString = "Kategória megnyitása",
                basic = true
            )
        )
    }

    @GetMapping("")
    fun view(model: Model, auth: Authentication): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (showPermission.validate(user).not()) {
            return permissionDenied(
                model, user, adminMenuService, auditLog, "files",
                "GET /files", showPermission.permissionString
            )
        }

        val columns = submittedDescriptor.getColumns()
        val rows = submittedDescriptor.getTableData(listFilesInView())
        val controlActionForCategory = listOf(
            ControlAction(
                "Megnyitás",
                "cdn/{id}",
                "visibility",
                showPermission,
                100,
                true,
                usageString = "File megnyitása",
                basic = true
            ),
            ControlAction(
                "Törlés",
                "delete/{id}",
                "delete",
                deletePermission,
                200,
                false,
                usageString = "File törlése",
                basic = true
            )
        )
        return renderOverviewPage(
            model, user, view, titlePlural, titleSingular, description,
            columns, rows, controlActionForCategory, listOf()
        )
    }

    private fun listFilesInView(): List<FileVirtualEntity> {
        return storageService.listObjects().map { FileVirtualEntity(it.first, "${it.second / 1024} KB") }
    }

    @GetMapping("/cdn/**")
    fun redirectCdn(request: HttpServletRequest): String {
        val requestPath = request.getAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE).toString()
        val objectPath = requestPath.substringAfter("/admin/control/files/cdn/", "").urlDecode()
        if (objectPath.isEmpty()) throw ResponseStatusException(HttpStatus.NOT_FOUND)
        return "redirect:" + storageService.getObjectUrl(objectPath)
            .orElseThrow { ResponseStatusException(HttpStatus.NOT_FOUND) }
    }

    @GetMapping("/delete/**")
    fun deleteConfirm(model: Model, auth: Authentication, request: HttpServletRequest): String {
        val requestPath = request.getAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE).toString()
        val objectPath = requestPath.substringAfter("/admin/control/files/delete/", "")
        if (objectPath.isEmpty()) throw ResponseStatusException(HttpStatus.NOT_FOUND)
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (deletePermission.validate(user).not()) {
            return permissionDenied(
                model, user, adminMenuService, auditLog, "files",
                "GET /delete/$objectPath", deletePermission.permissionString
            )
        }

        model.addAttribute("title", titleSingular)
        model.addAttribute("view", view)
        model.addAttribute("id", objectPath)
        model.addAttribute("user", user)
        model.addAttribute("item", objectPath)

        return "delete"
    }

    @PostMapping("/delete/**")
    fun delete(request: HttpServletRequest, model: Model, auth: Authentication): String {
        val requestPath = request.getAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE).toString()
        val objectPath = requestPath.substringAfter("/admin/control/files/delete/", "")
        if (objectPath.isEmpty()) throw ResponseStatusException(HttpStatus.NOT_FOUND)
        val user = auth.getUser()
        if (deletePermission.validate(user).not()) {
            return permissionDenied(
                model, user, adminMenuService, auditLog, "files",
                "POST /delete/$objectPath", deletePermission.permissionString
            )
        }

        auditLog.delete(user, "files", objectPath)
        storageService.deleteObject(objectPath)

        return "redirect:/admin/control/$view"
    }

}
