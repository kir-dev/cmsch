package hu.bme.sch.cmsch.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.reflect.full.declaredMemberProperties

class PermissionListsTest {

    // Deliberately not offered in the permission editors
    private val notListed = setOf(
        "APP_IMPORT_CONTROL", // full application import, ADMIN only
        "USER_DELETE", // deleting users is SUPERUSER only
        "GROUP_DELETE", // deleting groups is SUPERUSER only
    )

    private fun unlisted(group: PermissionGroup): List<String> {
        val listed = group.allPermissions().toSet()
        return group::class.declaredMemberProperties
            .mapNotNull { it.getter.call(group) as? PermissionValidator }
            .filter { it !in listed && it.permissionString !in notListed }
            .map { it.permissionString }
    }

    @Test
    fun everyControlPermissionIsListed() {
        assertEquals(emptyList<String>(), unlisted(ControlPermissions))
    }

    @Test
    fun everyStaffPermissionIsListed() {
        assertEquals(emptyList<String>(), unlisted(StaffPermissions))
    }
}
