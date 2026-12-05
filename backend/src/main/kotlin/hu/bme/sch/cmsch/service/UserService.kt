package hu.bme.sch.cmsch.service

import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.dto.UserConfig
import hu.bme.sch.cmsch.dto.virtual.GroupMemberVirtualEntity
import hu.bme.sch.cmsch.model.RoleType
import hu.bme.sch.cmsch.model.UserEntity
import hu.bme.sch.cmsch.repository.GroupToUserMappingRepository
import hu.bme.sch.cmsch.repository.GuildToUserMappingRepository
import hu.bme.sch.cmsch.repository.UserRepository
import hu.bme.sch.cmsch.repository.UserSelectorView
import org.slf4j.LoggerFactory
import org.springframework.resilience.annotation.Retryable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.ObjectMapper
import java.sql.SQLException
import java.util.*

@Suppress("RedundantModalityModifier") // Spring transactional proxy requires it not to be final
@Service
open class UserService(
    private val users: UserRepository,
    private val groupMapping: GroupToUserMappingRepository,
    private val guildMapping: GuildToUserMappingRepository,
    private val objectMapper: ObjectMapper
) {

    private val log = LoggerFactory.getLogger(javaClass)
    private val userConfigReader = objectMapper.readerFor(UserConfig::class.java)

    @Retryable(value = [SQLException::class], maxRetries = 5, delay = 500L, multiplier = 1.5)
    @Transactional(readOnly = false, isolation = Isolation.SERIALIZABLE)
    open fun save(user: UserEntity) {
        if (user.email.isNullOrBlank()) user.email = null
        if (user.secondaryEmail.isNullOrBlank()) user.secondaryEmail = null
        users.save(user)
    }

    @Transactional(readOnly = true)
    open fun getById(id: String): UserEntity = users.findByInternalId(id).orElseThrow()

    @Transactional(readOnly = true)
    open fun getByUserId(id: Int): UserEntity = users.findById(id).orElseThrow()

    @Transactional(readOnly = true)
    open fun findByInternalId(internalId: String): Optional<UserEntity> {
        return users.findByInternalId(internalId)
    }

    @Transactional(readOnly = true)
    open fun findByEmailIgnoreCase(email: String): Optional<UserEntity> {
        return users.findByEmailIgnoreCase(email)
    }

    @Transactional(readOnly = true)
    open fun findAll(): Iterable<UserEntity> = users.findAll()

    @Transactional(readOnly = true)
    open fun findAllUserSelectorView(): Iterable<UserSelectorView> = users.findAllSelectorView()

    @Transactional(readOnly = true)
    open fun exists(id: String) = users.existsByInternalId(id)

    @Transactional(readOnly = true)
    open fun searchByCmschId(cmschId: String): Optional<UserEntity> {
        return users.findByCmschId(cmschId)
    }

    @Transactional(readOnly = true)
    open fun allMembersOfGroup(groupName: String): Collection<GroupMemberVirtualEntity> {
        if (groupName.isBlank())
            return listOf()
        val groupUsers = users.findAllByGroupName(groupName)
        val userNeptuns = groupUsers.map { it.neptun }.filter { isRealNeptun(it) }.toSet()
        val userEmails = groupUsers.mapNotNull { it.email?.lowercase() }.filter { it.isNotBlank() }.toSet()

        // Users are listed one by one; a mapping row only when it isn't one of those users (by neptun or email),
        // and mapping rows are merged by neptun only when it is a real neptun code (not blank or "N/A")
        val mappings = groupMapping.findAllByGroupName(groupName)
            .filter { it.neptun !in userNeptuns && it.email?.lowercase() !in userEmails }
            .groupBy { if (isRealNeptun(it.neptun)) it.neptun else "#${it.id}" }
            .values
            .map { it.first() }
            .map { GroupMemberVirtualEntity(0, it.fullName, it.neptun ?: "", findGuildFor(it.neptun ?: ""), "-") }
        val members = groupUsers
            .map { GroupMemberVirtualEntity(0, it.fullName, it.neptun, it.guild.displayName, resolveRoleStatus(it)) }

        return (mappings + members).sortedBy { it.name }
    }

    private fun isRealNeptun(neptun: String?) = !neptun.isNullOrBlank() && neptun != "N/A"

    private fun resolveRoleStatus(it: UserEntity) =
        if (it.role.value <= RoleType.BASIC.value) "Résztvevő"
        else if (it.role.value <= RoleType.ATTENDEE.value) "Jelentkezett"
        else "Rendező"

    private fun findGuildFor(neptun: String): String {
        return guildMapping.findByNeptun(neptun)
            .map { it.guild.displayName }
            .orElse("-")
    }

    fun resolveConfig(config: String): UserConfig {
        if (config.isBlank())
            return UserConfig()
        return try {
            userConfigReader.readValue(config)
        } catch (e: Exception) {
            log.warn("Invalid user config, using the defaults: {}", e.message)
            UserConfig()
        }
    }

    @Transactional(readOnly = false)
    open fun saveUserConfig(user: CmschUser, config: UserConfig) {
        val configValue = objectMapper.writerFor(UserConfig::class.java).writeValueAsString(config)
        users.findById(user.id).ifPresent {
            it.config = configValue
            users.save(it)
        }
    }

}
