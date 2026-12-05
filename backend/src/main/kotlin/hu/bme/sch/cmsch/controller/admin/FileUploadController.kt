package hu.bme.sch.cmsch.controller.admin

import hu.bme.sch.cmsch.component.app.ApplicationComponent
import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.service.*
import hu.bme.sch.cmsch.util.getUser
import hu.bme.sch.cmsch.util.permissionDenied
import hu.bme.sch.cmsch.util.urlEncode
import jakarta.annotation.PostConstruct
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.*
import org.springframework.web.multipart.MultipartFile
import java.text.Normalizer
import kotlin.uuid.Uuid

@Controller
@RequestMapping("/admin/control/upload-file")
class FileUploadController(
    private val adminMenuService: AdminMenuService,
    private val applicationComponent: ApplicationComponent,
    private val auditLog: AuditLogService,
    private val storageService: StorageService
) {

    private val permissionControl = ControlPermissions.PERMISSION_UPLOAD_FILES

    @PostConstruct
    fun init() {
        adminMenuService.registerEntry(
            ApplicationComponent.CONTENT_CATEGORY, AdminMenuEntry(
                "Fájlfeltöltés",
                "cloud_upload",
                "/admin/control/upload-file",
                2,
                permissionControl
            )
        )
    }

    @GetMapping("")
    fun view(model: Model, auth: Authentication, @RequestParam(defaultValue = "no") uploaded: String): String =
        uploadPage(
            model, auth.getUser(), uploaded, permissionControl, "file-upload", "GET /upload-file", "uploadFile",
            adminMenuService, auditLog, applicationComponent
        )

    @PostMapping("")
    fun uploadImage(
        model: Model,
        auth: Authentication,
        @RequestParam names: List<String>,
        @RequestParam keepNames: Boolean?,
        @RequestBody files: List<MultipartFile>
    ): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (permissionControl.validate(user).not()) {
            return permissionDenied(
                model, user, adminMenuService, auditLog, "file-upload",
                "POST /upload-file", permissionControl.permissionString
            )
        }

        if (names.size != files.size) {
            throw IllegalArgumentException("The length of names and files does not match")
        }
        val newNames = mutableListOf<String>()
        for ((file, name) in files.zip(names)) {
            val newName = renameFile(keepNames, file.originalFilename ?: "", name)
            storageService.saveNamedObject("public", newName, file).ifPresent {
                auditLog.create(user, "file-upload", "public/$newName")
                newNames.add(it)
            }
        }
        val links = newNames.joinToString(",") { it.urlEncode() }
        return "redirect:/admin/control/upload-file?uploaded=${links}"
    }

    private fun renameFile(keepNames: Boolean?, originalFilename: String, name: String): String {
        val extension = originalFilename.substringAfterLast(".")
        val keptName = toSafeFileName(name)
        if (keepNames != true || keptName.isBlank()) {
            val newName = name.replace(" ", "_")
                .replace(Regex("[^A-Za-z0-9_]+"), "")
                .uppercase() + "_${Uuid.generateV7()}"
            return "$newName.$extension"
        }

        // Never overwrite an existing object with a kept name, suffix it instead
        var candidate = "$keptName.$extension"
        var counter = 1
        while (storageService.exists("public", candidate)) {
            candidate = "${keptName}-${counter++}.$extension"
        }
        return candidate
    }

    /** Transliterates accented letters and keeps only characters that need no URL encoding. */
    private fun toSafeFileName(name: String): String =
        Normalizer.normalize(name.trim(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("\\s+"), "_")
            .replace(Regex("[^A-Za-z0-9._-]+"), "")
            .trim('.')

}

/**
 * The GET of the file and the gallery upload pages: the upload form, or the 403 page (audited with [component] and
 * [endpoint]) without [permission]. [uploaded] tells the page whether it was opened after an upload.
 */
internal fun uploadPage(
    model: Model,
    user: CmschUser,
    uploaded: String,
    permission: PermissionValidator,
    component: String,
    endpoint: String,
    view: String,
    adminMenuService: AdminMenuService,
    auditLog: AuditLogService,
    applicationComponent: ApplicationComponent,
): String {
    adminMenuService.addPartsForMenu(user, model)
    if (permission.validate(user).not()) {
        return permissionDenied(model, user, adminMenuService, auditLog, component, endpoint, permission.permissionString)
    }

    model.addAttribute("user", user)
    model.addAttribute("uploaded", uploaded)
    model.addAttribute("baseUrl", applicationComponent.adminSiteUrl)
    model.addAttribute("permission", permission.permissionString)

    return view
}
