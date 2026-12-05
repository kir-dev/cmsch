package hu.bme.sch.cmsch.addon.nova

import hu.bme.sch.cmsch.component.form.FormComponent
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*
import java.security.MessageDigest

@RestController
@RequestMapping("/api/nova")
@ConditionalOnBooleanProperty(value = ["hu.bme.sch.cmsch.ext.nova"])
@ConditionalOnBean(FormComponent::class)
class NovaIntegrationController(
    @param:Value("\${hu.bme.sch.cmsch.token.nova-in:}") private val validTokenIn: String,
    private val service: NovaIntegrationService
) {

    private val log = LoggerFactory.getLogger(javaClass)

    @PostMapping("/valid-users")
    fun updateValidSignups(
        @RequestHeader(defaultValue = "none") token: String,
        @RequestBody emails: List<String>
    ): ResponseEntity<String> {
        if (token == "none") {
            log.info("[NOVA/VALID-USERS] No token presents")
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build()
        }
        if (!isTokenValid(token)) {
            log.info("[NOVA/VALID-USERS] Invalid token")
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Invalid token")
        }

        val count = service.updateSubmissions(emails)
        log.info("[NOVA/VALID-USERS] Updated {} users", count)
        return ResponseEntity.ok("OK")
    }

    @PostMapping("/validate/{mode}/{email}/{value}")
    fun changeUserValidation(
        @RequestHeader(defaultValue = "none") token: String,
        @PathVariable mode: String,
        @PathVariable email: String,
        @PathVariable value: String,
        @RequestBody(required = false) body: String?
    ): ResponseEntity<Any> {
        if (token == "none") {
            log.info("[NOVA/VALID-USERS] No token presents")
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build()
        }
        if (!isTokenValid(token)) {
            log.info("[NOVA/VALID-USERS] Invalid token")
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Invalid token")
        }

        log.info("[NOVA/VALID-USERS] Setting status {} of {} to '{}'", mode, email, value)

        val status = value.equals("ok", ignoreCase = true)
        val updated = when (mode) {
            "payment" -> service.setPaymentStatus(email, status, body)
            "avatar" -> service.setAvatarStatus(email, status, body)
            "cv" -> service.setCvStatus(email, status, body)
            "details" -> service.setDetailsStatus(email, status, body)
            else -> return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Invalid mode! Use: payment, avatar, cv, details")
        }
        if (updated == 0) {
            log.info("[NOVA/VALID-USERS] Nothing to update for mode {}", mode)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Nothing matched")
        }
        return ResponseEntity.ok("ok")
    }

    private fun isTokenValid(token: String): Boolean =
        validTokenIn.isNotBlank() && MessageDigest.isEqual(token.toByteArray(), validTokenIn.toByteArray())

    @GetMapping("/users")
    fun fetchSubmissions(
        @RequestHeader(defaultValue = "none") token: String,
    ): ResponseEntity<Any> {
        if (token == "none") {
            log.info("[NOVA/VALID-USERS] No token presents")
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build()
        }
        if (!isTokenValid(token)) {
            log.info("[NOVA/VALID-USERS] Invalid token")
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Invalid token")
        }

        val users = service.fetchSubmissions()
            .filter { it.email.isNotBlank() }
        log.info("[NOVA/VALID-USERS] Listing {} users", users.size)
        return ResponseEntity.ok(users)
    }
    
}
