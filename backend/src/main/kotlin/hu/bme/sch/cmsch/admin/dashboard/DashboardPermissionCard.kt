package hu.bme.sch.cmsch.admin.dashboard

import hu.bme.sch.cmsch.service.PermissionValidator

class DashboardPermissionCard(
    override val id: Int,
    override val title: String = "Jogosultságok",
    val permission: String,
    val description: String = "Ez a jog szükséges ennek az oldalnak az módosításához és olvasásához.",
    val icon: String = "local_police",
    override val wide: Boolean,
) : DashboardComponent {

    override val type: String = pascalToKebab(javaClass.simpleName)

    companion object {
        const val READ_DESCRIPTION = "Ez a jog szükséges ennek az oldalnak az olvasásához."

        /** The usual permission card of a page: shows [permission] with the "needed to read this page" text. */
        fun forPermission(
            permission: PermissionValidator,
            id: Int = 1,
            description: String = READ_DESCRIPTION,
            wide: Boolean = false,
        ) = DashboardPermissionCard(id, permission = permission.permissionString, description = description, wide = wide)
    }

}