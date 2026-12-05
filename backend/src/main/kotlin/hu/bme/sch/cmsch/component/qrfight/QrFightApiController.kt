package hu.bme.sch.cmsch.component.qrfight

import hu.bme.sch.cmsch.config.OwnershipType
import hu.bme.sch.cmsch.config.StartupPropertyConfig
import hu.bme.sch.cmsch.model.RoleType
import hu.bme.sch.cmsch.util.getUserOrNull
import hu.bme.sch.cmsch.util.isAvailableForRole
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.*

@RestController
@RequestMapping("/api")
@ConditionalOnBean(QrFightComponent::class)
class QrFightApiController(
    private val qrFightComponent: QrFightComponent,
    private val qrFightService: QrFightService,
    private val startupPropertyConfig: StartupPropertyConfig
) {

    private val log = LoggerFactory.getLogger(javaClass)

    @GetMapping("/levels")
    fun getLevels(auth: Authentication?): ResponseEntity<QrFightOverviewView> {
        val user = auth.getUserOrNull()
        if (!qrFightComponent.enabled || !qrFightComponent.minRole.isAvailableForRole(user?.role ?: RoleType.GUEST))
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build()
        return ResponseEntity.ok(when (startupPropertyConfig.tokenOwnershipMode) {
            OwnershipType.USER -> qrFightService.getLevelsForUsers(user)
            OwnershipType.GROUP -> qrFightService.getLevelsForGroups(user?.groupId, user?.groupName ?: "")
        })
    }

    @GetMapping("/qrfight/tower/{selector}")
    fun updateValidSignups(
        @RequestParam(defaultValue = "none") token: String,
        @PathVariable selector: String
    ): ResponseEntity<QrFightTowerDto> {
        if (token == "none") {
            log.info("[QRFIGHT] No token presents")
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build()
        }
        if (!qrFightComponent.apiTokens.split(",").map { it.trim() }.contains("$selector:$token")) {
            log.info("[QRFIGHT] Invalid token for selector '{}'", selector)
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(QrFightTowerDto())
        }

        log.info("[QRFIGHT] Fetched tower '{}' by token", selector)
        return ResponseEntity.ok(qrFightService.getTowerDetails(selector))
    }
}
