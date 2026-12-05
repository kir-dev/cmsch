package hu.bme.sch.cmsch.admin.characterization

import hu.bme.sch.cmsch.component.login.CmschUserPrincipal
import hu.bme.sch.cmsch.model.AuditLogEntity
import hu.bme.sch.cmsch.model.RoleType
import hu.bme.sch.cmsch.model.UserEntity
import hu.bme.sch.cmsch.repository.AuditLogRepository
import hu.bme.sch.cmsch.repository.UserRepository
import hu.bme.sch.cmsch.service.ControlPermissions
import hu.bme.sch.cmsch.service.StaffPermissions
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.scheduling.TaskScheduler
import org.springframework.scheduling.Trigger
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.RequestPostProcessor
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.context.WebApplicationContext
import java.security.KeyPairGenerator
import java.time.Duration
import java.time.Instant
import java.util.*
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Shared setup for the admin characterization tests (see docs/admin-refactor/02-plan.md, V2–V4).
 *
 * - Boots the full application with the `test` profile (seeded H2) and **every** component enabled.
 * - Scheduled jobs are disabled so the database does not change while the tests run.
 * - All subclasses share one Spring context (same configuration), so the seeded data is identical for them.
 *   Tests that mutate data must restore it or use their own personas/entities.
 */
@SpringBootTest(
    properties = [
        "hu.bme.sch.cmsch.component.load.kirpay=true",
        "hu.bme.sch.cmsch.component.load.pushnotification=true",
        "hu.bme.sch.cmsch.startup.filesystem-storage-path=build/test-cdn/",
    ]
)
@ActiveProfiles("test")
@Import(AdminTestSupport.NoSchedulingConfig::class)
abstract class AdminTestSupport {

    @Autowired
    lateinit var wac: WebApplicationContext

    @Autowired
    lateinit var userRepository: UserRepository

    @Autowired
    lateinit var auditLogRepository: AuditLogRepository

    lateinit var mvc: MockMvc

    /** Every default validator passes for admins, so this persona sees every page. */
    lateinit var superuser: CmschUserPrincipal

    /** STAFF with a small, mixed permission set: some pages allowed, some actions denied. */
    lateinit var staffLimited: CmschUserPrincipal

    /** STAFF without any permission: every permission check fails. */
    lateinit var staffNone: CmschUserPrincipal

    @BeforeEach
    fun setUpMockMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(wac)
            .apply<DefaultMockMvcBuilder>(springSecurity())
            .build()
        // Always created in the same order, so their ids are the same in every run
        superuser = persona("superuser", RoleType.SUPERUSER)
        staffLimited = persona("staff-limited", RoleType.STAFF, LIMITED_PERMISSIONS.map { it.permissionString })
        staffNone = persona("staff-none", RoleType.STAFF)
    }

    /**
     * Creates (once) a user row for the persona; the admin menu loads the user from the database on every request.
     * Each persona has its own internalId, so the per-user menu cache never mixes permission sets.
     */
    fun persona(key: String, role: RoleType, permissions: List<String> = listOf()): CmschUserPrincipal {
        val internalId = "characterization-$key"
        val entity = userRepository.findByInternalId(internalId).orElseGet {
            userRepository.save(
                UserEntity(
                    internalId = internalId,
                    fullName = "Characterization $key",
                    email = "$key@characterization.test",
                    role = role,
                    permissions = permissions.joinToString(","),
                    provider = "test",
                )
            )
        }
        return CmschUserPrincipal(
            id = entity.id,
            internalId = entity.internalId,
            role = role,
            permissionsAsList = permissions,
            userName = entity.fullName,
            groupId = null,
            groupName = "",
        )
    }

    fun asUser(user: CmschUserPrincipal): RequestPostProcessor =
        authentication(
            UsernamePasswordAuthenticationToken(user, null, listOf(SimpleGrantedAuthority("ROLE_${user.role.name}")))
        )

    fun lastAuditId(): Int = auditLogRepository.findAll().maxOfOrNull { it.id } ?: 0

    fun auditSince(id: Int): List<AuditLogEntity> =
        auditLogRepository.findAll().filter { it.id > id }.sortedBy { it.id }

    companion object {
        val LIMITED_PERMISSIONS = listOf(
            StaffPermissions.PERMISSION_SHOW_NEWS,
            StaffPermissions.PERMISSION_CREATE_NEWS,
            StaffPermissions.PERMISSION_EDIT_NEWS,
            StaffPermissions.PERMISSION_SHOW_EVENTS,
            StaffPermissions.PERMISSION_SHOW_TOKENS,
            StaffPermissions.PERMISSION_SHOW_RIDDLES,
            ControlPermissions.PERMISSION_CONTROL_NEWS,
            ControlPermissions.PERMISSION_SHOW_FILES,
        )

        @JvmStatic
        @DynamicPropertySource
        fun dynamicProperties(registry: DynamicPropertyRegistry) {
            // The push notification service parses a Firebase service account key on startup; give it a throwaway one.
            val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val pem = Base64.getEncoder().encodeToString(keyPair.private.encoded)
            registry.add("hu.bme.sch.cmsch.google.service-account-key") {
                """{"project_id":"characterization","client_email":"test@characterization.test","private_key":"$pem"}"""
            }
        }
    }

    /** Replaces the scheduler so no @Scheduled job runs during the tests. */
    @TestConfiguration
    class NoSchedulingConfig {
        @Bean
        @Primary
        fun taskScheduler(): TaskScheduler = NoOpTaskScheduler
    }

    object NoOpTaskScheduler : TaskScheduler {
        private val parked = Executors.newSingleThreadScheduledExecutor { Thread(it).apply { isDaemon = true } }
        private fun never(): ScheduledFuture<*> = parked.schedule({}, 3650, TimeUnit.DAYS)

        override fun schedule(task: Runnable, trigger: Trigger): ScheduledFuture<*> = never()
        override fun schedule(task: Runnable, startTime: Instant): ScheduledFuture<*> = never()
        override fun scheduleAtFixedRate(task: Runnable, startTime: Instant, period: Duration): ScheduledFuture<*> = never()
        override fun scheduleAtFixedRate(task: Runnable, period: Duration): ScheduledFuture<*> = never()
        override fun scheduleWithFixedDelay(task: Runnable, startTime: Instant, delay: Duration): ScheduledFuture<*> = never()
        override fun scheduleWithFixedDelay(task: Runnable, delay: Duration): ScheduledFuture<*> = never()
    }
}
