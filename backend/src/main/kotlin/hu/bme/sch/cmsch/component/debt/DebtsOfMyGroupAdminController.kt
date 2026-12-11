package hu.bme.sch.cmsch.component.debt

import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.controller.admin.ControlAction
import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.INVALID_ID_ERROR
import hu.bme.sch.cmsch.controller.admin.SimpleEntityPage
import hu.bme.sch.cmsch.service.*
import hu.bme.sch.cmsch.service.ImplicitPermissions.PERMISSION_IMPLICIT_HAS_GROUP
import hu.bme.sch.cmsch.util.getUser
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import kotlin.jvm.optionals.getOrNull

@Controller
@RequestMapping("/admin/control/debts-of-my-group")
@ConditionalOnBean(DebtComponent::class)
class DebtsOfMyGroupAdminController(
    private val userService: UserService,
    private val productService: ProductService,
    component: DebtComponent,
    services: EntityPageServices,
) : SimpleEntityPage<SoldProductEntity>(
    "debts-of-my-group",
    SoldProductEntity::class, ::SoldProductEntity,
    "Tartozás", "Csoportom tartozásai",
    "Ha a tartozáshoz a pénzt odaadta neked a kolléga, akkor pipáld ki itt. " +
            "Onnantól a te felelősséged lesz majd elszámolni a gazdaságisnak.",

    services,
    { user -> productService.getAllDebtsByGroup(userService.getByUserId(user.id)) },

    permission = PERMISSION_IMPLICIT_HAS_GROUP,

    component,

    adminMenuIcon = "fact_check",
    adminMenuPriority = 7,

    controlActions = mutableListOf(
        ControlAction(
            "Fizetve",
            "payed/{id}",
            "check_circle_outline",
            PERMISSION_IMPLICIT_HAS_GROUP,
            100,
            false,
            "A tétel fizetve"
        )
    )
) {

    private val payPermission = PERMISSION_IMPLICIT_HAS_GROUP

    @GetMapping("/payed/{id}")
    fun setDebtsStatus(@PathVariable id: Int, model: Model, auth: Authentication): String {
        val user = auth.getUser()
        adminMenuService.addPartsForMenu(user, model)
        if (payPermission.validate(user).not()) {
            return forbidden(model, user, "GET /$view/payed/$id", payPermission)
        }

        val entity = productService.findTransactionById(id).getOrNull()
        if (entity == null) {
            model.addAttribute("error", INVALID_ID_ERROR)
            model.addAttribute("user", user)
            return "admin404"
        }
        if (entity.responsibleGroupId != currentGroupId(user)) {
            return forbidden(model, user, "GET /$view/payed/$id (debt of another group)", payPermission)
        }

        model.addAttribute("title", "Tartozás")
        model.addAttribute("view", view)
        model.addAttribute("id", id)
        model.addAttribute("user", user)
        model.addAttribute("item", entity.toString())
        return "payed"
    }

    @PostMapping("/payed/{id}")
    fun payed(@PathVariable id: Int, model: Model, auth: Authentication): String {
        val user = auth.getUser()
        if (payPermission.validate(user).not()) {
            return forbidden(model, user, "POST /$view/payed/$id", payPermission)
        }

        val entity = productService.findTransactionById(id).getOrNull()
        if (entity == null) {
            adminMenuService.addPartsForMenu(user, model)
            model.addAttribute("error", INVALID_ID_ERROR)
            model.addAttribute("user", user)
            return "admin404"
        }
        if (entity.responsibleGroupId != currentGroupId(user)) {
            return forbidden(model, user, "POST /$view/payed/$id (debt of another group)", payPermission)
        }

        if (!entity.payed) {
            productService.setTransactionPayed(id, user)
            auditLog.edit(user, component.component, "debt $id marked as paid " +
                    "('${entity.product}'(${entity.price} JMF) of '${entity.ownerName}'(${entity.ownerId}))")
        }
        return "redirect:/admin/control/debts-of-my-group"
    }

    /** The user's group as stored now; the session principal keeps the group the user had at login. */
    private fun currentGroupId(user: CmschUser): Int? = userService.getByUserId(user.id).groupId

}
