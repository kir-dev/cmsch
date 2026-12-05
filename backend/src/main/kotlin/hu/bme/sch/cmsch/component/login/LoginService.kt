package hu.bme.sch.cmsch.component.login

import hu.bme.sch.cmsch.component.login.authsch.AuthschProfile
import hu.bme.sch.cmsch.component.login.google.GoogleUserInfoResponse
import hu.bme.sch.cmsch.component.login.keycloak.KeycloakUserInfoResponse
import hu.bme.sch.cmsch.component.team.TeamService
import hu.bme.sch.cmsch.config.AUTHSCH
import hu.bme.sch.cmsch.config.GOOGLE
import hu.bme.sch.cmsch.config.KEYCLOAK
import hu.bme.sch.cmsch.config.StartupPropertyConfig
import hu.bme.sch.cmsch.model.*
import hu.bme.sch.cmsch.repository.GroupRepository
import hu.bme.sch.cmsch.repository.GroupToUserMappingRepository
import hu.bme.sch.cmsch.repository.GuildToUserMappingRepository
import hu.bme.sch.cmsch.repository.RoleToUserMappingRepository
import hu.bme.sch.cmsch.repository.UserDetailsByInternalIdMappingRepository
import hu.bme.sch.cmsch.service.AdminMenuService
import hu.bme.sch.cmsch.service.UserProfileGeneratorService
import hu.bme.sch.cmsch.service.UserService
import hu.bme.sch.cmsch.util.transaction
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import java.util.*

@Service
class LoginService(
    private val users: UserService,
    private val profileService: UserProfileGeneratorService,
    private val groupToUserMapping: GroupToUserMappingRepository,
    private val userDetailsByInternalIdMapping: UserDetailsByInternalIdMappingRepository,
    private val guildToUserMapping: GuildToUserMappingRepository,
    private val roleToUserMapping: RoleToUserMappingRepository,
    private val groups: GroupRepository,
    private val loginComponent: LoginComponent,
    private val unitScopeComponent: UnitScopeComponent,
    private val startupPropertyConfig: StartupPropertyConfig,
    private val adminMenuService: AdminMenuService,
    private val transactionManager: PlatformTransactionManager,
    private val teamService: Optional<TeamService>
) {

    private val log = LoggerFactory.getLogger(javaClass)
    private val userLocks = InternalIdLocks()

    fun fetchUserEntity(profile: AuthschProfile): UserEntity {
        val lock = userLocks.lockForKey(profile.internalId)
        try {
            var user: UserEntity
            val existingByInternalId = users.findByInternalId(profile.internalId)
            if (existingByInternalId.isPresent) {
                user = existingByInternalId.get()
                log.info("Logging in with existing user ${user.fullName} as authsch user")
            } else {
                val existingByEmail =
                    if (!profile.email.isNullOrBlank()) users.findByEmailIgnoreCase(profile.email!!) else Optional.empty()
                if (existingByEmail.isPresent) {
                    user = existingByEmail.get()
                    log.info("Logging in with existing user ${user.fullName} (found by email) as authsch user, internalId updated from ${user.internalId} to ${profile.internalId}")
                    user.internalId = profile.internalId
                    if (hasUnprovenPassword(user))
                        dropUnprovenPassword(user, AUTHSCH)
                } else {
                    user = UserEntity(
                        0,
                        profile.internalId,
                        profile.neptun ?: "N/A",
                        "",
                        profile.fullName,
                        "",
                        profile.email,
                        role = RoleType.BASIC,
                        secondaryEmail = profile.secondaryEmail,
                        groupName = "", group = null,
                        guild = GuildType.UNKNOWN, major = MajorType.UNKNOWN,
                        provider = AUTHSCH
                    )
                    log.info("Logging in with new user ${user.fullName} internalId: ${user.internalId} as authsch user")
                }
            }
            transactionManager.transaction(readOnly = true) { updateFieldsForAuthsch(user, profile) }
            transactionManager.transaction(readOnly = false) { users.save(user) }
            adminMenuService.invalidateUser(user.internalId)
            return user
        } finally {
            lock.unlock()
        }
    }

    fun fetchGoogleUserEntity(profile: GoogleUserInfoResponse): UserEntity {
        val lock = userLocks.lockForKey(profile.internalId)
        try {
            var user: UserEntity
            val existingByInternalId = users.findByInternalId(profile.internalId)
            if (existingByInternalId.isPresent) {
                user = existingByInternalId.get()
                log.info("Logging in with existing user ${user.fullName} as google user")
            } else {
                if (loginComponent.rejectUnverifiedEmail && !profile.emailVerified) {
                    log.warn("Rejecting google login for ${profile.email}: email is not verified")
                    throw LoginRejectedException("A belépéshez megerősített email cím szükséges.")
                }
                val existingByEmail =
                    if (profile.email.isNotBlank()) users.findByEmailIgnoreCase(profile.email) else Optional.empty()
                if (existingByEmail.isPresent) {
                    user = existingByEmail.get()
                    if (profile.emailVerified && hasUnprovenPassword(user)) {
                        dropUnprovenPassword(user, GOOGLE)
                    } else if (loginComponent.restrictCrossProviderMerge && user.provider != GOOGLE) {
                        log.warn("Rejecting google login for ${profile.email}: existing account belongs to provider '${user.provider}'")
                        throw LoginRejectedException("Ehhez az email címhez másik bejelentkezési mód tartozik.")
                    }
                    log.info("Logging in with existing user ${user.fullName} (found by email) as google user, internalId updated from ${user.internalId} to ${profile.internalId}")
                    user.internalId = profile.internalId
                } else {
                    user = UserEntity(
                        0,
                        profile.internalId.take(254),
                        "N/A",
                        "",
                        "${profile.familyName} ${profile.givenName}".take(254),
                        "",
                        profile.email.take(254).ifBlank { null },
                        role = RoleType.BASIC,
                        groupName = "", group = null,
                        guild = GuildType.UNKNOWN, major = MajorType.UNKNOWN,
                        provider = GOOGLE,
                        profilePicture = profile.picture.take(254)
                    )
                    log.info("Logging in with new user ${user.fullName} internalId: ${user.internalId} as google user profile picture: ${profile.picture}")
                }
            }
            transactionManager.transaction(readOnly = true) { updateFieldsForGoogle(user, profile.email) }
            transactionManager.transaction(readOnly = false) { users.save(user) }
            adminMenuService.invalidateUser(user.internalId)
            return user
        } finally {
            lock.unlock()
        }
    }

    private fun updateFieldsForGoogle(user: UserEntity, profileEmail: String) {
        // Generate CMSch id if not present
        if (user.cmschId.isBlank()) {
            profileService.generateProfileIdForUser(user)
        }

        // Grant admin by email
        if (isListedAddress(loginComponent.googleAdminAddresses, profileEmail)) {
            log.info("Granting ADMIN for ${user.fullName}")
            raiseRole(user, RoleType.ADMIN)
            user.detailsImported = true
        }

        grantGuildAndGroup(user)
        grantRole(user)

        // Assign a fallback group if the user still doesn't have one
        if (user.groupName.isBlank()) {
            groups.findByName(loginComponent.fallbackGroupName).ifPresent {
                user.groupName = it.name
                user.group = it
                user.detailsImported = true
            }
        }

        // If fallback is still not found, set the group name to empty string
        if (user.groupName != user.group?.name)
            user.groupName = user.group?.name ?: ""
    }

    private fun updateFieldsForAuthsch(user: UserEntity, profile: AuthschProfile) {
        // Generate CMSch id if not present
        if (user.cmschId.isBlank()) {
            profileService.generateProfileIdForUser(user)
        }

        // Update user profile values
        if (profile.neptun != null) {
            user.neptun = profile.neptun ?: user.neptun
        }
        if (profile.email != null && profile.email.isNotBlank() == true) {
            user.email = profile.email ?: user.email
        }

        if (!profile.secondaryEmail.isNullOrBlank()) {
            user.secondaryEmail = profile.secondaryEmail
        }

        // Grant admin by BME directory address
        val authschAdminAddresses = loginComponent.authschAdminAddresses.split(Regex(", *")).filter { it.isNotBlank() }
        if (profile.email != null && authschAdminAddresses.any { it.equals(profile.email, ignoreCase = true) }) {
            log.info("Granting ADMIN for ${user.fullName}")
            raiseRole(user, RoleType.ADMIN)
            user.detailsImported = true
        }

        grantGuildAndGroup(user)
        grantRole(user)

        if (user.internalId.isNotBlank() && !user.detailsImported) {
            userDetailsByInternalIdMapping.findByInternalId(user.internalId).ifPresent {
                if (it.allDetailsImported()) {
                    user.neptun = it.neptun!!
                    user.role = it.role!!
                    user.groupName = it.groupName!!
                    user.group = groups.findByName(it.groupName.toString()).orElse(null)
                    user.guild = it.guild!!
                    user.major = it.major!!
                    user.permissions = it.permissions!!
                    user.profilePicture = it.profilePicture!!
                    user.profileTopMessage = it.profileTopMessage!!
                }
                user.detailsImported = true
            }
        }

        if (user.neptun.isNotBlank()) {
            guildToUserMapping.findByNeptun(user.neptun).ifPresent {
                user.guild = it.guild
                user.detailsImported = true
            }
        }

        // Assign groups and roles
        if (profile.activeMemberships.isNotEmpty() && user.role.value < RoleType.ADMIN.value) {
            assignStaffRole(profile, user)
            assignAdminRole(profile, user)
            assignOrganizerGroup(profile, user)
        }

        // Override superuser roles
        if (startupPropertyConfig.sysadmins.split(",").contains(user.internalId)) {
            log.info("Granting SUPERUSER for ${user.fullName}")
            user.role = RoleType.SUPERUSER
        }

        // Assign using unit-scope
        val bmeUnitScopes = profile.unitScopes
        if (unitScopeComponent.unitScopeGrantsEnabled && !bmeUnitScopes.isNullOrEmpty()) {
            if (bmeUnitScopes.any { it.bme }) {
                processUnitScopeStatus(user,
                    unitScopeComponent.bmeGrantRoleAttendee,
                    unitScopeComponent.bmeGrantRolePrivileged,
                    unitScopeComponent.bmeGrantGroupName)
            }
            if (bmeUnitScopes.any { it.active }) {
                processUnitScopeStatus(user,
                    unitScopeComponent.activeGrantRoleAttendee,
                    unitScopeComponent.activeGrantRolePrivileged,
                    unitScopeComponent.activeGrantGroupName)
            }
            if (bmeUnitScopes.any { it.newbie }) {
                processUnitScopeStatus(user,
                    unitScopeComponent.newbieGrantRoleAttendee,
                    unitScopeComponent.newbieGrantRolePrivileged,
                    unitScopeComponent.newbieGrantGroupName)
            }
            if (bmeUnitScopes.any { it.vik }) {
                processUnitScopeStatus(user,
                    unitScopeComponent.vikGrantRoleAttendee,
                    unitScopeComponent.vikGrantRolePrivileged,
                    unitScopeComponent.vikGrantGroupName)
            }
            if (bmeUnitScopes.any { it.vik && it.newbie }) {
                processUnitScopeStatus(user,
                    unitScopeComponent.vikNewbieGrantRoleAttendee,
                    unitScopeComponent.vikNewbieGrantRolePrivileged,
                    unitScopeComponent.vikNewbieGrantGroupName)
            }
            if (bmeUnitScopes.any { it.vbk }) {
                processUnitScopeStatus(user,
                    unitScopeComponent.vbkGrantRoleAttendee,
                    unitScopeComponent.vbkGrantRolePrivileged,
                    unitScopeComponent.vbkGrantGroupName)
            }
            if (bmeUnitScopes.any { it.vbk && it.newbie }) {
                processUnitScopeStatus(user,
                    unitScopeComponent.vbkNewbieGrantRoleAttendee,
                    unitScopeComponent.vbkNewbieGrantRolePrivileged,
                    unitScopeComponent.vbkNewbieGrantGroupName)
            }
        }
        // Assigned only when the claim is actually present
        if (bmeUnitScopes != null) {
            user.unitScopes = bmeUnitScopes.joinToString(", ")
        }

        // Assign fallback group if user still don't have one
        if (user.groupName.isBlank()) {
            groups.findByName(loginComponent.fallbackGroupName).ifPresent {
                user.groupName = it.name
                user.group = it
            }
        }

        // If fallback is still not found, set the group name to empty string
        if (user.groupName != user.group?.name)
            user.groupName = user.group?.name ?: ""
    }

    private fun grantGuildAndGroup(user: UserEntity) {
        if (user.detailsImported) return
        var alreadySetGroupAndGuild = false
        if (user.neptun.isNotBlank()) {
            groupToUserMapping.findByNeptun(user.neptun).ifPresent {
                user.major = it.major
                addUserToGroup(user, it)
                user.detailsImported = true
                alreadySetGroupAndGuild = true
            }
        }

        if (!user.email.isNullOrBlank() && !alreadySetGroupAndGuild) {
            groupToUserMapping.findByEmailIgnoreCase(user.email!!).ifPresent {
                user.major = it.major
                addUserToGroup(user, it)
                user.detailsImported = true
            }
        }
    }

    private fun grantRole(user: UserEntity) {
        if (user.role.value > RoleType.BASIC.value) return
        var applied = false
        if (user.neptun.isNotBlank()) {
            roleToUserMapping.findByNeptun(user.neptun).ifPresent {
                user.role = it.role
                applied = true
            }
        }
        if (!applied && !user.email.isNullOrBlank()) {
            roleToUserMapping.findByEmailIgnoreCase(user.email!!).ifPresent {
                user.role = it.role
            }
        }
    }

    private fun addUserToGroup(user: UserEntity, groupMapping: GroupToUserMappingEntity) {
        val group = groups.findByName(groupMapping.groupName)
        if (teamService.isPresent && group.isPresent) {
            teamService.get().addUserToGroup(user, group.get())
        } else {
            user.groupName = groupMapping.groupName
            user.group = group.orElse(null)
        }
    }

    private fun processUnitScopeStatus(
        user: UserEntity,
        grantRoleAttendee: Boolean,
        grantRolePrivileged: Boolean,
        grantGroupName: String
    ) {
        if (grantRoleAttendee)
            raiseRole(user, RoleType.ATTENDEE)
        if (grantRolePrivileged)
            raiseRole(user, RoleType.PRIVILEGED)
        if (grantGroupName.isNotBlank() && user.group?.leaveable != false) {
            groups.findByName(grantGroupName).ifPresent {
                user.groupName = it.name
                user.group = it
            }
        }
    }

    private fun assignStaffRole(
        profile: AuthschProfile,
        user: UserEntity
    ) {
        val staffGroups = loginComponent.staffGroups
            .split(',')
            .mapNotNull { it.toLongOrNull() }
            .toLongArray()
        if (staffGroups.isEmpty())
            return

        val grantStaffRole = profile.activeMemberships.any { staffGroups.contains(it.id) }

        if (grantStaffRole) {
            log.info("Granting STAFF for ${user.fullName}")
            user.role = RoleType.STAFF

            if (user.groupName.isBlank()) {
                groups.findByName(loginComponent.staffGroupName).ifPresent {
                    user.groupName = it.name
                    user.group = it
                }
            }
        }
    }

    private fun assignAdminRole(
        profile: AuthschProfile,
        user: UserEntity
    ) {
        val adminGroups = loginComponent.adminGroups
            .split(',')
            .mapNotNull { it.toLongOrNull() }
            .toLongArray()
        if (adminGroups.isEmpty())
            return

        val grantAdminRole = profile.activeMemberships.any { adminGroups.contains(it.id) }

        if (grantAdminRole) {
            log.info("Granting ADMIN for ${user.fullName}")
            user.role = RoleType.ADMIN
        }
    }

    private fun assignOrganizerGroup(
        profile: AuthschProfile,
        user: UserEntity
    ) {
        val organizerGroups = loginComponent.organizerGroups
            .split(',')
            .mapNotNull { it.toLongOrNull() }
            .toLongArray()
        if (organizerGroups.isEmpty())
            return

        val memberOfAnyOrganizerGroups = profile.activeMemberships.any { organizerGroups.contains(it.id) }

        if (memberOfAnyOrganizerGroups && user.role.value < RoleType.STAFF.value) {
            groups.findByName(loginComponent.organizerGroupName).ifPresent {
                log.info("Identified organizer: ${user.fullName}")
                user.groupName = it.name
                user.group = it
            }
        }
    }

    fun fetchKeycloakUserEntity(profile: KeycloakUserInfoResponse): UserEntity {
        val lock = userLocks.lockForKey(profile.sid)
        try {
            var user: UserEntity
            val existingByInternalId = users.findByInternalId(profile.sid)
            if (existingByInternalId.isPresent) {
                user = existingByInternalId.get()
                log.info("Logging in with existing user ${user.fullName} as keycloak user")
            } else {
                if (loginComponent.rejectUnverifiedEmail && !profile.emailVerified) {
                    log.warn("Rejecting keycloak login for ${profile.email}: email is not verified")
                    throw LoginRejectedException("A belépéshez megerősített email cím szükséges.")
                }
                val existingByEmail =
                    if (!profile.email.isBlank()) users.findByEmailIgnoreCase(profile.email) else Optional.empty()
                if (existingByEmail.isPresent) {
                    user = existingByEmail.get()
                    if (profile.emailVerified && hasUnprovenPassword(user)) {
                        dropUnprovenPassword(user, KEYCLOAK)
                    } else if (loginComponent.restrictCrossProviderMerge && user.provider != KEYCLOAK) {
                        log.warn("Rejecting keycloak login for ${profile.email}: existing account belongs to provider '${user.provider}'")
                        throw LoginRejectedException("Ehhez az email címhez másik bejelentkezési mód tartozik.")
                    }
                    log.info("Logging in with existing user ${user.fullName} (found by email) as keycloak user, internalId updated from ${user.internalId} to ${profile.sid}")
                    user.internalId = profile.sid
                } else {
                    user = UserEntity(
                        0,
                        profile.sid,
                        "N/A",
                        "",
                        "${profile.familyName} ${profile.givenName}",
                        profile.preferredUsername,
                        profile.email.ifBlank { null },
                        role = RoleType.BASIC,
                        groupName = "", group = null,
                        guild = GuildType.UNKNOWN, major = MajorType.UNKNOWN,
                        provider = KEYCLOAK,
                        profilePicture = ""
                    )
                    log.info("Logging in with new user ${user.fullName} internalId: ${user.internalId} as keycloak user")
                }
            }
            updateFieldsForKeycloak(profile, user)
            users.save(user)
            adminMenuService.invalidateUser(user.internalId)
            return user
        } finally {
            lock.unlock()
        }
    }

    private fun updateFieldsForKeycloak(profile: KeycloakUserInfoResponse, user: UserEntity) {
        // Generate CMSch id if not present
        if (user.cmschId.isBlank()) {
            profileService.generateProfileIdForUser(user)
        }

        // Grant admin by email
        if (isListedAddress(loginComponent.keycloakAdminAddresses, profile.email)) {
            log.info("Granting ADMIN for ${user.fullName}")
            raiseRole(user, RoleType.ADMIN)
            user.detailsImported = true
        }

        // Grant roles by keycloak role names
        if (profile.groups.contains(loginComponent.keycloakStaffRole)) {
            log.info("Granting STAFF for ${user.fullName}")
            raiseRole(user, RoleType.STAFF)
            user.detailsImported = true
        }

        if (profile.groups.contains(loginComponent.keycloakAdminRole)) {
            log.info("Granting ADMIN for ${user.fullName}")
            raiseRole(user, RoleType.ADMIN)
            user.detailsImported = true
        }

        if (profile.groups.contains(loginComponent.keycloakSuperuserRole)) {
            log.info("Granting SUPERUSER for ${user.fullName}")
            user.role = RoleType.SUPERUSER
            user.detailsImported = true
        }

        grantGuildAndGroup(user)
        grantRole(user)

        // Assign fallback group if user still don't have one
        if (user.groupName.isBlank()) {
            groups.findByName(loginComponent.fallbackGroupName).ifPresent {
                user.groupName = it.name
                user.group = it
                user.detailsImported = true
            }
        }

        // If fallback is still not found, set the group name to empty string
        if (user.groupName != user.group?.name)
            user.groupName = user.group?.name ?: ""
    }

    private fun raiseRole(user: UserEntity, role: RoleType) {
        if (user.role < role)
            user.role = role
    }

    private fun isListedAddress(addresses: String, email: String?): Boolean {
        if (email.isNullOrBlank()) return false
        return addresses.split(Regex(", *")).any { it.isNotBlank() && it.equals(email, ignoreCase = true) }
    }

    /**
     * A password account whose owner never proved the address (unconfirmed, or confirmation was off).
     * An SSO login with the same address takes it over, and the password must not keep working.
     */
    private fun hasUnprovenPassword(user: UserEntity) =
        user.password != null && (!user.emailConfirmed || !loginComponent.emailConfirmationEnabled)

    private fun dropUnprovenPassword(user: UserEntity, provider: String) {
        log.info("Dropping unconfirmed password of user ${user.fullName}, taken over by $provider login")
        user.password = null
        user.confirmationToken = null
        user.passwordResetToken = null
        user.passwordResetTokenExpiration = null
        user.provider = provider
    }

}
