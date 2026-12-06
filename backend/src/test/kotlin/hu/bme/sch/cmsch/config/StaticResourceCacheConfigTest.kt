package hu.bme.sch.cmsch.config

import jakarta.servlet.Filter
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.core.Ordered
import org.springframework.core.io.ClassPathResource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.util.DigestUtils
import org.springframework.web.context.WebApplicationContext
import org.springframework.web.servlet.resource.ResourceUrlEncodingFilter

private const val IMMUTABLE = "max-age=31536000, public, immutable"
private const val PROD_DEFAULT = "max-age=86400, no-transform"

/**
 * Boots the whole application (in-memory H2) with the production static-resource cache settings, and goes through
 * the real security filter chain, so headers written by Spring Security are covered too.
 */
@SpringBootTest(
    properties = [
        "spring.web.resources.cache.cachecontrol.max-age=86400",
        "spring.web.resources.cache.cachecontrol.no-transform=true",
    ]
)
class StaticResourceCacheConfigTest {

    @Autowired
    lateinit var context: WebApplicationContext

    @Autowired
    lateinit var resourceUrlEncodingFilter: FilterRegistrationBean<ResourceUrlEncodingFilter>

    lateinit var mockMvc: MockMvc

    @Autowired
    @Qualifier("springSecurityFilterChain")
    lateinit var securityFilterChain: Filter

    @Autowired
    @Qualifier("securityFilterChainRegistration")
    lateinit var securityFilterRegistration: Ordered

    @BeforeEach
    fun setUp() {
        // Same order as in the servlet container: the URL encoding filter must be inside Spring Security
        assertTrue(resourceUrlEncodingFilter.order > securityFilterRegistration.order)
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
            .addFilters<DefaultMockMvcBuilder>(securityFilterChain, resourceUrlEncodingFilter.filter!!)
            .build()
    }

    @Test
    fun vendorAssetsAreImmutable() {
        mockMvc.get("/vendor/qr-scanner-1.4.2/qr-scanner-worker.min.js").andExpect {
            status { isOk() }
            header { string("Cache-Control", IMMUTABLE) }
        }
    }

    @Test
    fun layoutEmitsHashedUrlsThatAreImmutable() {
        val html = mockMvc.get("/404").andReturn().response.contentAsString
        val style4Hash = DigestUtils.md5DigestAsHex(ClassPathResource("static/style4.css").contentAsByteArray)
        val scriptHash = DigestUtils.md5DigestAsHex(ClassPathResource("static/js/admin-script-4.js").contentAsByteArray)

        val hashedStyle = "/style4-$style4Hash.css"
        val hashedScript = "/js/admin-script-4-$scriptHash.js"
        assertNotNull(Regex("href=\"${Regex.escape(hashedStyle)}\"").find(html)) { html }
        assertNotNull(Regex("src=\"${Regex.escape(hashedScript)}\"").find(html)) { html }
        assertNotNull(Regex("href=\"/flatpickr_custom-[0-9a-f]{32}\\.css\"").find(html)) { html }
        assertNotNull(Regex("href=\"/tabulator_custom-[0-9a-f]{32}\\.css\"").find(html)) { html }
        // Vendor URLs are already versioned by their path
        assertNotNull(Regex("src=\"/vendor/flatpickr-4\\.6\\.13/flatpickr\\.min\\.js\"").find(html)) { html }

        for (url in listOf(hashedStyle, hashedScript)) {
            mockMvc.get(url).andExpect {
                status { isOk() }
                header { string("Cache-Control", IMMUTABLE) }
            }
        }
        val css = mockMvc.get(hashedStyle).andReturn().response.contentAsString
        // Left unversioned on purpose: /images/ keeps its short cache
        assertTrue(css.contains("url('/images/admin-bg-3.svg')"))
    }

    @Test
    fun hashedUrlWithWrongHashIsNotFound() {
        mockMvc.get("/style4-00000000000000000000000000000000.css").andExpect {
            status { isNotFound() }
        }
    }

    @Test
    fun unversionedOwnAssetsKeepTheDefaultCache() {
        for (url in listOf("/style4.css", "/scanner.css", "/tracker.css", "/js/admin-script-4.js")) {
            mockMvc.get(url).andExpect {
                status { isOk() }
                header { string("Cache-Control", PROD_DEFAULT) }
            }
        }
    }

    @Test
    fun imagesKeepTheDefaultCache() {
        mockMvc.get("/images/admin-bg-3.svg").andExpect {
            status { isOk() }
            header { string("Cache-Control", PROD_DEFAULT) }
        }
    }
}
