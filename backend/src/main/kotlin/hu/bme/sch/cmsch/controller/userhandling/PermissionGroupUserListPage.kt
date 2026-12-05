package hu.bme.sch.cmsch.controller.userhandling

import hu.bme.sch.cmsch.admin.GenerateOverview
import hu.bme.sch.cmsch.admin.OverviewType
import hu.bme.sch.cmsch.component.app.UserHandlingComponent
import hu.bme.sch.cmsch.controller.admin.ButtonAction
import hu.bme.sch.cmsch.controller.admin.ControlAction
import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.INVALID_ID_ERROR
import hu.bme.sch.cmsch.controller.admin.SimpleEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.model.IdentifiableEntity
import hu.bme.sch.cmsch.repository.PermissionGroupRepository
import hu.bme.sch.cmsch.repository.UserRepository
import hu.bme.sch.cmsch.service.*
import hu.bme.sch.cmsch.service.StaffPermissions.PERMISSION_SHOW_PERMISSION_GROUPS
import hu.bme.sch.cmsch.util.getUser
import hu.bme.sch.cmsch.util.transaction
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.transaction.TransactionDefinition
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import kotlin.jvm.optionals.getOrNull

data class PermissionGroupsForUsersDto(
    @property:GenerateOverview(renderer = OverviewType.ID, columnName = "ID", order = -1)
    override var id: Int = 0,

    @property:GenerateOverview(columnName = "Teljes név", order = 1, useForSearch = true)
    var name: String = "",

    @property:GenerateOverview(columnName = "Csoport", order = 2, useForSearch = true)
    var group: String = "",

    @property:GenerateOverview(columnName = "Neptun", order = 3, useForSearch = true)
    var neptun: String = "",

    @property:GenerateOverview(columnName = "Email", order = 4, useForSearch = true)
    var email: String = "",

    @property:GenerateOverview(columnName = "Szerep", order = 5, useForSearch = true)
    var role: String = "",

) : IdentifiableEntity

@Controller
@RequestMapping("/admin/control/permission-groups-for-users")
@ConditionalOnBean(UserHandlingComponent::class)
class PermissionGroupUserListPage(
    component: UserHandlingComponent,
    services: EntityPageServices,
    private val userRepository: UserRepository,
    private val permissionGroupRepository: PermissionGroupRepository,
) : SimpleEntityPage<PermissionGroupsForUsersDto>(
    "permission-groups-for-users",
    PermissionGroupsForUsersDto::class, ::PermissionGroupsForUsersDto,
    "Jogkör felhasználói", "Jogkör felhasználói",
    "A kiválasztott jogkörhöz tartozó felhasználók",

    services,
    {
        listOf()
    },

    permission = PERMISSION_SHOW_PERMISSION_GROUPS,

    component,

    adminMenuIcon = "account_box",
    adminMenuPriority = 4,
    ignoreFromMenu = true,

    searchSettings = calculateSearchSettings<PermissionGroupsForUsersDto>(false),
) {

    private val removePermission = StaffPermissions.PERMISSION_EDIT_USERS

    @GetMapping("/{id}")
    fun viewPermissionGroup(model: Model, auth: Authentication, @PathVariable id: Int): String {
        val controlActionsForView = mutableListOf(
            ControlAction(
                "Törlés",
                "$id/remove/{id}",
                "close",
                removePermission,
                200,
                usageString = "Jogkör elvétele",
                basic = false,
                post = true,
            )
        )
        val buttonActionsForView = mutableListOf(
            ButtonAction(
                "Vissza",
                "back",
                PERMISSION_SHOW_PERMISSION_GROUPS,
                100,
                "arrow_back",
                false
            ),
            ButtonAction(
                "Jogkör kiosztása",
                "$id/assign-permissions",
                StaffPermissions.PERMISSION_SHOW_USERS,
                120,
                "shield_person",
                true
            ),
        )

        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (showPermission.validate(user).not()) {
            return forbidden(model, user, "GET /$view/$id", showPermission)
        }
        // The page lists users' names, neptun codes and roles
        if (StaffPermissions.PERMISSION_SHOW_USERS.validate(user).not()) {
            return forbidden(model, user, "GET /$view/$id", StaffPermissions.PERMISSION_SHOW_USERS)
        }

        val permissionGroup = transactionManager.transaction { permissionGroupRepository.findById(id).getOrNull() }
        if (permissionGroup == null) {
            model.addAttribute("error", INVALID_ID_ERROR)
            model.addAttribute("user", user)
            return "admin404"
        }

        val columns = descriptor.getColumns()
        val overview = transactionManager.transaction(readOnly = true) {
            userRepository.findAllByPermissionGroupsNot("")
                .filter { permissionGroup.key.isNotEmpty() && it.permissionGroups.split(",").contains(permissionGroup.key) }
                .map {
                    PermissionGroupsForUsersDto(
                        id = it.id,
                        name = it.fullName,
                        group = it.groupName,
                        neptun = it.neptun,
                        role = it.role.displayName
                    )
                }
        }
        val rows = descriptor.getTableData(filterOverview(user, overview))
        return renderOverview(
            model, user, columns, rows, controlActionsForView, searchSettings,
            title = "${permissionGroup.displayName} jogkör felhasználói",
            titleSingular = "${permissionGroup.displayName} jogkör felhasználói",
            buttons = buttonActionsForView,
        )
    }

    @PostMapping("/{permissionGroupId}/remove/{userId}")
    fun removePermissionGroupFromUser(auth: Authentication, model: Model, @PathVariable permissionGroupId: Int, @PathVariable userId: Int): String {
        val user = auth.getUser()
        if (removePermission.validate(user).not()) {
            return forbidden(model, user, "POST /$view/$permissionGroupId/remove/$userId", removePermission)
        }

        val found = transactionManager.transaction(readOnly = false, isolation = TransactionDefinition.ISOLATION_REPEATABLE_READ) {
            val userToModify = userRepository.findById(userId).getOrNull()
            val permissionGroup = permissionGroupRepository.findById(permissionGroupId).getOrNull()
            if (userToModify == null || permissionGroup == null)
                return@transaction false
            userToModify.permissionGroups = userToModify.permissionGroups
                .split(",")
                .filter { !it.trim().equals(permissionGroup.key, ignoreCase = true) }
                .joinToString(",")
            userRepository.save(userToModify)
            auditLog.edit(user, component.component, "Removed permission group: ${permissionGroup.key} for user ${userToModify.fullName}")
            adminMenuService.invalidateUser(userToModify.internalId)
            true
        }
        if (!found) {
            adminMenuService.addPartsForMenu(user, model)
            model.addAttribute("error", INVALID_ID_ERROR)
            model.addAttribute("user", user)
            return "admin404"
        }

        return "redirect:/admin/control/$view/${permissionGroupId}"
    }

    @GetMapping("/{id}/assign-permissions")
    fun redirectToAssignView(@PathVariable id: Int) = "redirect:/admin/control/permission-groups-assign/$id"

    @GetMapping("/back")
    fun redirectToUsersView() = "redirect:/admin/control/permission-groups"

}
