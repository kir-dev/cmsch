package hu.bme.sch.cmsch.component.riddle

import hu.bme.sch.cmsch.config.StartupPropertyConfig
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.boot.info.BuildProperties
import org.springframework.core.env.Environment
import org.springframework.web.bind.annotation.*
import java.security.MessageDigest

private const val INVALID_TOKEN = "invalid-token"
private const val OK = "ok"
private const val DISABLED = "ok"

@RestController
@ConditionalOnBean(RiddleComponent::class)
@RequestMapping("/remote-api/riddle")
@CrossOrigin(originPatterns = ["*"], allowedHeaders = ["*"])
class RiddleMicroserviceController(
    private val riddleComponent: RiddleComponent,
    private val riddleCacheManager: RiddleCacheManager,
    private val startupPropertyConfig: StartupPropertyConfig,
    private val env: Environment,
    private val buildProperties: BuildProperties?,
) {

    private val log = LoggerFactory.getLogger(javaClass)

    /** A blank management token disables the remote API; the comparison is constant-time. */
    private fun tokenInvalid(token: String): Boolean {
        val expected = startupPropertyConfig.managementToken
        return expected.isBlank() || !MessageDigest.isEqual(token.toByteArray(), expected.toByteArray())
    }

    private val hiddenSettings = setOf(
        riddleComponent::userBanList.name, riddleComponent::groupBanList.name,
        riddleComponent::userShadowBanList.name, riddleComponent::groupShadowBanList.name,
    )

    @PostMapping("/reload-riddle-and-category-cache")
    fun reloadRiddleAndCategoryCache(@RequestHeader token: String): String {
        if (!startupPropertyConfig.riddleMicroserviceEnabled) {
            return DISABLED
        }
        if (tokenInvalid(token)) {
            return INVALID_TOKEN
        }
        log.info("Calling remote command: reloadRiddleAndCategoryCache")
        riddleCacheManager.resetCache(persistMapping = false, overrideMappings = false)
        riddleComponent.updateBanLists()
        return OK
    }

    @PostMapping("/reload-all")
    fun reloadAll(@RequestHeader token: String): String {
        if (!startupPropertyConfig.riddleMicroserviceEnabled) {
            return DISABLED
        }
        if (tokenInvalid(token)) {
            return INVALID_TOKEN
        }
        log.info("Calling remote command: reloadAll")
        riddleCacheManager.resetCache(persistMapping = false, overrideMappings = true)
        return OK
    }

    @PostMapping("/save-all")
    fun saveAll(@RequestHeader token: String): String {
        if (!startupPropertyConfig.riddleMicroserviceEnabled) {
            return DISABLED
        }
        if (tokenInvalid(token)) {
            return INVALID_TOKEN
        }
        log.info("Calling remote command: saveAll")
        riddleCacheManager.resetCache(persistMapping = true, overrideMappings = true)
        return OK
    }

    @PostMapping("/force-unlock-everything")
    fun forceUnlockEverything(@RequestHeader token: String): String {
        if (!startupPropertyConfig.riddleMicroserviceEnabled) {
            return DISABLED
        }
        if (tokenInvalid(token)) {
            return INVALID_TOKEN
        }
        log.info("Calling remote command: forceUnlockEverything")
        riddleCacheManager.forceUnlock()
        return OK
    }

    @PostMapping("/ping")
    fun ping(@RequestHeader token: String): String {
        if (!startupPropertyConfig.riddleMicroserviceEnabled) {
            return DISABLED
        }
        if (tokenInvalid(token)) {
            return INVALID_TOKEN
        }
        log.info("Calling remote command: ping")
        riddleComponent.allSettings.filter { it.property !in hiddenSettings }.forEach {
            log.info("${it.component}.${it.property} = ${it.getValue()}")
        }
        log.info("cmsch.frontend.production-url = ${env.getProperty("cmsch.frontend.production-url")}")
        return "PONG ${startupPropertyConfig.nodeName} ${buildProperties?.version ?: "n/a"}"
    }

}
