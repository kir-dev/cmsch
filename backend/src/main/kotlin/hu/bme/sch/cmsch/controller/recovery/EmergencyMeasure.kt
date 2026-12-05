package hu.bme.sch.cmsch.controller.recovery

import hu.bme.sch.cmsch.component.form.FormElement
import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.model.UserEntity
import hu.bme.sch.cmsch.service.AuditLogService

interface EmergencyMeasure {

    val displayName: String
    val description: String
    val order: Int

    fun getFields(user: CmschUser): List<FormElement>

    fun executeMeasure(user: CmschUser, index: Int, params: Map<String, String>): String

}

/** Records each affected user's previous role and permissions, so an emergency measure can be undone by hand. */
internal fun auditPreviousRoles(auditLog: AuditLogService, actor: CmschUser, measure: String, users: List<UserEntity>) {
    users.forEach {
        auditLog.edit(
            actor, EMERGENCY_MEASURE_VIEW,
            "'$measure' changes ${it.internalId}@${it.fullName}: previous role=${it.role}, " +
                    "permissions=${it.permissions}, permissionGroups=${it.permissionGroups}"
        )
    }
}
