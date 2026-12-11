package hu.bme.sch.cmsch.controller.admin

import hu.bme.sch.cmsch.service.UserNoLongerExistsException
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.bind.annotation.ExceptionHandler
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

const val USER_NO_LONGER_EXISTS_MESSAGE = "A felhasználód nem található, jelentkezz be újra."

@ControllerAdvice
class UserNoLongerExistsAdvice {

    private val log = LoggerFactory.getLogger(javaClass)

    @ExceptionHandler(UserNoLongerExistsException::class)
    fun handleUserNoLongerExists(e: UserNoLongerExistsException, request: HttpServletRequest): String {
        log.warn("Logging out user '{}' because it no longer exists in the database (path: {})",
            e.internalId, request.requestURI)
        SecurityContextHolder.clearContext()
        request.getSession(false)?.invalidate()
        return "redirect:" + loginRedirectUrl()
    }

    companion object {
        // Same target as the OAuth2 login page / failure handler in SecurityConfig
        fun loginRedirectUrl(): String =
            "/oauth2/authorization?error=" + URLEncoder.encode(USER_NO_LONGER_EXISTS_MESSAGE, StandardCharsets.UTF_8)
    }
}
