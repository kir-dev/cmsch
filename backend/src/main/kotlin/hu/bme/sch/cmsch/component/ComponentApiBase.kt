package hu.bme.sch.cmsch.component

import hu.bme.sch.cmsch.component.app.ComponentApiServices
import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.model.RoleType
import hu.bme.sch.cmsch.service.*
import hu.bme.sch.cmsch.setting.MutableSetting
import hu.bme.sch.cmsch.setting.Setting
import hu.bme.sch.cmsch.setting.SettingType
import hu.bme.sch.cmsch.util.getUser
import hu.bme.sch.cmsch.util.markdownToHtml
import hu.bme.sch.cmsch.util.permissionDenied
import jakarta.annotation.PostConstruct
import org.slf4j.LoggerFactory
import org.springframework.security.core.Authentication
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.multipart.MultipartRequest
import kotlin.jvm.optionals.getOrNull

abstract class ComponentApiBase(
    services: ComponentApiServices,
    val component: ComponentBase,
    private val permissionToShow: PermissionValidator,
    private val componentCategoryName: String = "",
    private val componentMenuName: String,
    private val componentMenuIcon: String = "settings",
    private val componentMenuPriority: Int = 100,
    private val insertComponentCategory: Boolean = true,
    private val componentCategory: String = component.javaClass.simpleName,
    private val documentationMarkdown: String? = null,
    documentationMenuName: String? = null
) {

    val adminMenuService = services.adminMenuService
    private val menuService = services.menuService
    private val auditLogService = services.auditLogService
    private val storageService = services.storageService

    private val log = LoggerFactory.getLogger(javaClass)
    private val docsTitle = documentationMenuName ?: "$componentCategoryName Dokumentáció"

    @PostConstruct
    fun init() {
        if (insertComponentCategory) {
            adminMenuService.registerCategory(
                componentCategory,
                AdminMenuCategory(componentCategoryName, component.menuPriority)
            )
        }
        registerMenuEntry(componentMenuName, componentMenuIcon, "settings")
        if (documentationMarkdown != null) {
            registerMenuEntry(docsTitle, "docs", "docs")
        }
        onInit()
    }

    private fun registerMenuEntry(name: String, icon: String, page: String) {
        adminMenuService.registerEntry(
            componentCategory,
            AdminMenuEntry(
                name, icon, "/admin/control/component/${component.component}/$page",
                componentMenuPriority, permissionToShow
            )
        )
    }

    /** Renders admin403 and audits the denial; [auditPermission] is what goes into the audit row. */
    protected fun forbidden(
        model: Model,
        user: CmschUser,
        endpoint: String,
        permission: PermissionValidator,
        auditPermission: PermissionValidator = permission,
    ): String = permissionDenied(
        model, user, adminMenuService, auditLogService, component.component, endpoint,
        auditPermission.permissionString, permission.permissionString
    )

    @GetMapping("/docs")
    fun docs(auth: Authentication, model: Model): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (permissionToShow.validate(user).not()) {
            return forbidden(model, user, "GET ${component.component}/docs", permissionToShow)
        }

        model.addAttribute("title", docsTitle)
        model.addAttribute(
            "markdownContent",
            markdownToHtml((documentationMarkdown ?: "").trimIndent())
        )

        return "docs"
    }

    @GetMapping("/settings")
    fun settings(auth: Authentication, model: Model): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (!permissionToShow.validate(user)) {
            return forbidden(model, user, "GET ${component.component}/settings", permissionToShow)
        }

        model.addAttribute("component", component.component)
        model.addAttribute("title", componentMenuName)
        model.addAttribute("settings", component.allSettings)
        model.addAttribute("user", user)
        model.addAttribute("permission", permissionToShow.permissionString)

        return "componentSettings"
    }

    @PostMapping("/settings")
    fun update(
        auth: Authentication,
        model: Model,
        @RequestParam allRequestParams: Map<String, String>,
        multipartRequest: MultipartRequest
    ): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (!permissionToShow.validate(user)) {
            return forbidden(model, user, "POST ${component.component}/settings", permissionToShow)
        }
        val newValues = StringBuilder("component-edit new value: ")
        component.allSettings.forEach { setting ->
            if (user.role.value < setting.minRoleToEdit.value) {
                log.warn("Ignoring setting {}.{}: role {} is below the role required to edit it ({})",
                    setting.component, setting.property, user.role, setting.minRoleToEdit)
                return@forEach
            }

            when (setting.type) {
                SettingType.BOOLEAN -> {
                    val property = allRequestParams[setting.property]
                    val value = property != null && property != "off"
                    applySetting(setting, if (value) "true" else "false", newValues)
                }

                SettingType.IMAGE -> {
                    multipartRequest.fileMap[setting.property]?.let {
                        if (it.size > 0) {
                            val (path, name) = setting.getStringValue().split("/")
                            val url = storageService.saveNamedObject(path, name, it).orElse("")
                            log.info("Uploading image {}.{} url: {}", setting.component, setting.property, url)
                            newValues.append(setting.property).append("=url@").append(url).append(", ")
                        }
                    }
                }

                SettingType.IMAGE_URL -> {
                    val urlInputValue = allRequestParams[setting.property]
                    val url = multipartRequest.fileMap[setting.property]
                        ?.let { file ->
                            if (file.size <= 0) return@let null
                            log.info("Uploading image {}.{} name: {}", setting.component, setting.property, file.name)
                            return@let storageService.saveObjectWithRandomName("public", file).getOrNull()
                        }
                        ?: urlInputValue
                    url?.let { applySetting(setting, it, newValues) }
                }

                else -> {
                    allRequestParams[setting.property]?.let { applySetting(setting, it, newValues) }
                }
            }
        }
        component.onPersist()
        auditLogService.edit(user, component.component, newValues.toString())
        RoleType.entries.forEach { role -> menuService.regenerateMenuCache(role) }
        onUpdate()
        return "redirect:/admin/control/component/${component.component}/settings"
    }

    /** Logs the new value, appends it to the audit text and stores it. */
    private fun applySetting(setting: Setting<*>, value: String, newValues: StringBuilder) {
        log.info("Changing the value of {}.{} to '{}'", setting.component, setting.property, value)
        newValues.append(setting.property).append("=").append(value).append(", ")
        (setting as MutableSetting<*>).parseAndSet(value)
    }

    open fun onUpdate() {
        // Settings updated
    }

    open fun onInit() {
        // The component is loaded
    }

}
