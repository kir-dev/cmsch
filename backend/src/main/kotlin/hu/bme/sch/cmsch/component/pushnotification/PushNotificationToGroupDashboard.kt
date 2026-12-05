package hu.bme.sch.cmsch.component.pushnotification

import hu.bme.sch.cmsch.admin.dashboard.DashboardComponent
import hu.bme.sch.cmsch.admin.dashboard.DashboardFormCard
import hu.bme.sch.cmsch.admin.dashboard.DashboardPage
import hu.bme.sch.cmsch.admin.dashboard.formElement
import hu.bme.sch.cmsch.component.form.FormElementType
import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.dto.CmschNotification
import hu.bme.sch.cmsch.repository.GroupRepository
import hu.bme.sch.cmsch.service.AdminMenuService
import hu.bme.sch.cmsch.service.AuditLogService
import hu.bme.sch.cmsch.service.ControlPermissions
import hu.bme.sch.cmsch.util.getUser
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam

private const val VIEW = "pushnotification-to-group"

@Controller
@RequestMapping("/admin/control/$VIEW")
@ConditionalOnBean(PushNotificationComponent::class)
class PushNotificationToGroupDashboard(
    adminMenuService: AdminMenuService,
    component: PushNotificationComponent,
    private val auditLogService: AuditLogService,
    private val notificationService: PushNotificationService,
    private val groupRepository: GroupRepository
) : DashboardPage(
    VIEW,
    "Push értesítés csapatnak",
    "Push Értesítés küldése csapatnak",
    false,
    adminMenuService,
    component,
    auditLogService,
    ControlPermissions.PERMISSION_SEND_NOTIFICATIONS,
    adminMenuCategory = null,
    "send",
    5
) {

    override fun getComponents(user: CmschUser, requestParams: Map<String, String>): List<DashboardComponent> {
        return listOf(
            permissionCard,
            getUserNotificationForm(requestParams),
        )
    }

    private val permissionCard = permissionCard(description = "Ez a jog szükséges ennek az oldalnak a megnyitásához.")

    fun getUserNotificationForm(requestParams: Map<String, String>): DashboardFormCard {
        return DashboardFormCard(
            2,
            false,
            "Push Értesítés Csapatoknak",
            "Értesítés küldése egy csapat tagjainak. Egy felhasználó csak akkor kapja meg az értesítést, ha engedélyezte azokat.",
            listOf(
                formElement(
                    "groupId", "Csapat", FormElementType.SEARCHABLE_SELECT,
                    values = getGroupList(),
                    note = "A csoport, ami tagjainak az értesítést küldöd",
                    required = true,
                    defaultValue = requestParams.getOrDefault("groupId", ""),
                ),
            ) + pushFields(requestParams),
            buttonCaption = "Küldés",
            buttonIcon = "send",
            action = "send-to-group",
            method = "post"
        )
    }

    @PostMapping("/send-to-group")
    fun send(auth: Authentication, @RequestParam allRequestParams: Map<String, String>): String {
        val user = auth.getUser()
        showPermission.requireFor(user)

        val groupIdString = allRequestParams.getOrDefault("groupId", "")
        val groupId = groupIdString.split(":")[0].toIntOrNull() ?: throw IllegalStateException("Invalid groupId format")
        val title = allRequestParams["title"] ?: throw IllegalStateException("The title must be provided!")
        val body = allRequestParams["body"] ?: throw IllegalStateException("The body must be provided!")
        val image = allRequestParams["image"]
        val url = allRequestParams["url"]
        auditLogService.fine(
            user,
            "pushnotification",
            "sent a push notification to group: $groupId title: $title, body: $body, image: $image url: $url"
        )

        val count = notificationService.sendToGroup(
            groupId,
            CmschNotification(title = title, body = body, image = image, link = url)
        )

        return pushSentRedirect(VIEW, 2, count, allRequestParams)
    }

    private fun getGroupList(): String =
        groupRepository.findAllThatExists()
            .sortedBy { it.name }
            .joinToString(",") {
                "${it.id}: ${it.name.replace(',', ' ')}"
            }
}
