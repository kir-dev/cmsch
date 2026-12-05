package hu.bme.sch.cmsch.component.leaderboard

import hu.bme.sch.cmsch.controller.admin.ButtonAction
import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.SimpleEntityPage
import hu.bme.sch.cmsch.model.IdentifiableEntity
import hu.bme.sch.cmsch.service.ControlPermissions.PERMISSION_CONTROL_LEADERBOARD
import hu.bme.sch.cmsch.service.StaffPermissions
import hu.bme.sch.cmsch.util.getUser
import hu.bme.sch.cmsch.util.setDownloadFileName
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.MediaType
import org.springframework.security.core.Authentication
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ResponseBody
import java.util.function.Supplier
import kotlin.reflect.KClass

/** The user and group toplist pages: a read-only list with a recalculate button and a CSV download. */
abstract class LeaderBoardAdminController<T : IdentifiableEntity>(
    view: String,
    classType: KClass<T>,
    supplier: Supplier<T>,
    title: String,
    description: String,

    services: EntityPageServices,
    component: LeaderBoardComponent,

    private val board: () -> List<T>,
    private val recalculate: () -> Unit,
    private val csvFileName: String,

    adminMenuPriority: Int = 1,
) : SimpleEntityPage<T>(
    view,
    classType, supplier,
    title, title,
    description,

    services,
    { board() },

    permission = StaffPermissions.PERMISSION_SHOW_LEADERBOARD,

    component,

    adminMenuIcon = "leaderboard",
    adminMenuPriority = adminMenuPriority,

    buttonActions = mutableListOf(
        ButtonAction(
            "Újraszámol",
            "refresh",
            PERMISSION_CONTROL_LEADERBOARD,
            500,
            "refresh",
            true
        ),
        ButtonAction(
            "Mentés",
            "save/csv",
            StaffPermissions.PERMISSION_SHOW_LEADERBOARD,
            600,
            "save",
            false
        )
    )
) {

    private val refreshPermission = PERMISSION_CONTROL_LEADERBOARD

    @GetMapping("/refresh")
    fun refreshTopList(model: Model, auth: Authentication): String {
        val user = auth.getUser()
        if (refreshPermission.validate(user).not()) {
            return forbidden(model, user, "GET /$view/refresh", refreshPermission)
        }

        recalculate()
        return "redirect:/admin/control/$view"
    }

    @ResponseBody
    @GetMapping("/save/csv", produces = [ MediaType.APPLICATION_OCTET_STREAM_VALUE ])
    fun saveAsCsv(auth: Authentication, response: HttpServletResponse): ByteArray {
        val user = auth.getUser()
        showPermission.requireFor(user)
        response.setDownloadFileName(csvFileName)
        return descriptor.exportToCsv(board()).toByteArray()
    }

}
