package hu.bme.sch.cmsch.controller.dashboard

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DebugDashboardHeaderMaskTest {

    @Test
    fun masksCredentialHeaders() {
        val masked = listOf(
            "Cookie", "authorization", "Proxy-Authorization", "X-CMSCH-Service-Account-Key",
            "X-CSRF-TOKEN", "x-xsrf-token", "X-Api-Secret",
        )
        val kept = listOf("Host", "User-Agent", "Accept", "X-Forwarded-For", "Referer")

        assertEquals(masked, masked.filter { DebugDashboard.isSensitiveHeader(it) })
        assertEquals(listOf<String>(), kept.filter { DebugDashboard.isSensitiveHeader(it) })
    }
}
