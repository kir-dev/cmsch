package hu.bme.sch.cmsch.component.key

import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.model.RoleType
import hu.bme.sch.cmsch.repository.GroupRepository
import hu.bme.sch.cmsch.repository.UserRepository
import hu.bme.sch.cmsch.service.AuditLogService
import hu.bme.sch.cmsch.service.TimeService
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.resilience.annotation.Retryable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import java.sql.SQLException

private const val ACCESS_KEY = "access-key"

@Service
@ConditionalOnBean(AccessKeyComponent::class)
class AccessKeyService(
    private val accessKeyRepository: AccessKeyRepository,
    private val accessKeyComponent: AccessKeyComponent,
    private val auditLogService: AuditLogService,
    private val clock: TimeService,
    private val userRepository: UserRepository,
    private val groupRepository: GroupRepository
) {

    private val log = LoggerFactory.getLogger(javaClass)

    @Retryable(value = [SQLException::class], maxRetries = 5, delay = 500L, multiplier = 1.5)
    @Transactional(readOnly = false, isolation = Isolation.SERIALIZABLE)
    fun validateKey(user: CmschUser, inputKey: String): AccessKeyResponse {
        val key = inputKey.trim()
        if (key.isEmpty()) {
            auditLogService.fine(user, ACCESS_KEY, "user tried an empty key")
            log.info("User {} tried an empty key", user.userName)
            return AccessKeyResponse(success = false,
                reason = accessKeyComponent.invalidCodeErrorMessage,
                refreshSession = false
            )
        }

        if (!accessKeyComponent.canOneUserUseMultiple
            && accessKeyRepository.findTop1ByUsedByUserId(user.id).isNotEmpty()) {

            auditLogService.fine(user, ACCESS_KEY, "user already used a key")
            log.info("User {} already used a key", user.userName)
            return AccessKeyResponse(success = false,
                reason = accessKeyComponent.youUsedErrorMessage,
                refreshSession = false
            )
        }

        val keys = accessKeyRepository.findTop1ByAccessKey(key)
        if (keys.isEmpty()) {
            auditLogService.fine(user, ACCESS_KEY, "invalid key: '$key'")
            log.info("User {} invalid key: {}", user.userName, key)
            return AccessKeyResponse(success = false,
                reason = accessKeyComponent.invalidCodeErrorMessage,
                refreshSession = false
            )
        }
        val selectedKey = keys.first()
        if (selectedKey.usedByUserId != 0) {
            auditLogService.fine(user, ACCESS_KEY, "already used key: $key by ${selectedKey.usedByUserName}")
            log.info("User {} already used key: {} by user {}", user.userName, key, selectedKey.usedByUserName)
            return AccessKeyResponse(success = false,
                reason = accessKeyComponent.alreadyUsedErrorMessage,
                refreshSession = false
            )
        }

        if (selectedKey.setRole && selectedKey.roleType.value >= RoleType.STAFF.value) {
            auditLogService.fine(user, ACCESS_KEY, "refused key with too high role: $key (${selectedKey.roleType})")
            log.warn("User {} tried key {} that grants too high role {}", user.userName, key, selectedKey.roleType)
            return AccessKeyResponse(success = false,
                reason = accessKeyComponent.invalidCodeErrorMessage,
                refreshSession = false
            )
        }

        selectedKey.usedByUserId = user.id
        selectedKey.usedByUserName = user.userName
        selectedKey.usedAt = clock.getTimeInSeconds()

        var changed = false
        var logMessage = ""
        val userEntity = userRepository.findById(user.id).orElseThrow()
        if (selectedKey.setGroup) {
            val group = groupRepository.findByName(selectedKey.groupName)
            if (group.isEmpty) {
                log.warn("User {} group {} does not exists for access key {}",
                    userEntity.userName, selectedKey.groupName, key)
            } else {
                userEntity.group = group.orElseThrow()
                userEntity.groupName = group.orElseThrow().name
                changed = true
                logMessage += "group:${userEntity.groupName} "
            }
        }
        if (selectedKey.setRole) {
            if (selectedKey.roleType.value > userEntity.role.value) {
                userEntity.role = selectedKey.roleType
                changed = true
                logMessage += "role:${userEntity.role}"
            } else {
                log.info("NOT granting {} for user {} for access key because higher role", selectedKey.roleType, userEntity.id)
            }
        }

        log.info("User {} used key {} and changed {}", userEntity.userName, key, logMessage)
        accessKeyRepository.save(selectedKey)
        userRepository.save(userEntity)
        return AccessKeyResponse(success = true, reason = "", refreshSession = changed)
    }

}
