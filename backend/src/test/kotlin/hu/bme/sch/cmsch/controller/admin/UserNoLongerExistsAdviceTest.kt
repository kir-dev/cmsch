package hu.bme.sch.cmsch.controller.admin

import hu.bme.sch.cmsch.service.UserNoLongerExistsException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpSession
import org.springframework.security.authentication.TestingAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder

class UserNoLongerExistsAdviceTest {

    @Test
    fun logsOutAndRedirectsToLogin() {
        SecurityContextHolder.getContext().authentication = TestingAuthenticationToken("missing-user", null)
        val session = MockHttpSession()
        val request = MockHttpServletRequest("GET", "/admin/control/basics").apply { setSession(session) }

        val view = UserNoLongerExistsAdvice().handleUserNoLongerExists(UserNoLongerExistsException("missing-user"), request)

        assertEquals(
            "redirect:/oauth2/authorization?error=A+felhaszn%C3%A1l%C3%B3d+nem+tal%C3%A1lhat%C3%B3%2C+jelentkezz+be+%C3%BAjra.",
            view
        )
        assertTrue(session.isInvalid)
        assertNull(SecurityContextHolder.getContext().authentication)
    }
}
