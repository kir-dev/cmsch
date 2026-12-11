package hu.bme.sch.cmsch.config

import jakarta.servlet.DispatcherType
import org.springframework.boot.autoconfigure.web.WebProperties
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.Ordered
import org.springframework.http.CacheControl
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistration
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import org.springframework.web.servlet.resource.ResourceUrlEncodingFilter
import org.springframework.web.servlet.resource.VersionResourceResolver
import java.time.Duration

/**
 * Long-term caching for the admin panel's static assets.
 *
 * - `/vendor/` paths contain the library version, so they never change in place.
 * - Our own CSS/JS is served at content-hashed URLs (e.g. `/style4-<md5>.css`); templates get them through
 *   `@{...}` -> `response.encodeURL` -> [ResourceUrlEncodingFilter]. The hashed URLs are handled by a separate
 *   handler with a one-year cache, while the plain URLs keep the default static resource cache settings.
 * - Everything else (`/images/`, `/docs-icons/`, uploaded files) is left to the default handlers.
 */
@Configuration
class StaticResourceCacheConfig(
    private val webProperties: WebProperties
) : WebMvcConfigurer {

    override fun addResourceHandlers(registry: ResourceHandlerRegistry) {
        registry.addResourceHandler("/vendor/**")
            .addResourceLocations("classpath:/static/vendor/")
            .setCacheControl(IMMUTABLE)

        for ((directory, files) in OWN_ASSETS) {
            // Longer, so more specific than the plain patterns below and Spring Boot's "/**": hashed requests end up here
            registry.addResourceHandler(*patterns(directory, files, "-*"))
                .addResourceLocations("classpath:/static$directory")
                .setCacheControl(IMMUTABLE)
                .withVersionedChain()

            // The plain URLs need the version resolver too: ResourceUrlProvider builds the hashed URL with the handler
            // matching the plain path. The wildcard is needed as well, because for an exact pattern the path within
            // the mapping is empty and ResourceUrlProvider falls through to the unversioned "/**" handler.
            registry.addResourceHandler(*patterns(directory, files, "*"))
                .addResourceLocations("classpath:/static$directory")
                .withDefaultCache()
                .withVersionedChain()
        }
    }

    /**
     * Rewrites `@{...}` links in templates to the hashed URLs. It must run after Spring Security's filter chain,
     * whose DisableEncodeUrlFilter makes `encodeURL` a no-op for every wrapper below it.
     */
    @Bean
    fun adminResourceUrlEncodingFilter(): FilterRegistrationBean<ResourceUrlEncodingFilter> {
        val registration = FilterRegistrationBean(ResourceUrlEncodingFilter())
        registration.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ERROR)
        registration.order = Ordered.LOWEST_PRECEDENCE
        return registration
    }

    private fun ResourceHandlerRegistration.withVersionedChain(): ResourceHandlerRegistration {
        resourceChain(true).addResolver(VersionResourceResolver().addContentVersionStrategy("/**"))
        return this
    }

    /** The cache settings Spring Boot applies to its own static resource handler (1 day in prod). */
    private fun ResourceHandlerRegistration.withDefaultCache(): ResourceHandlerRegistration {
        val cache = webProperties.resources.cache
        cache.period?.let { setCachePeriod(it.seconds.toInt()) }
        cache.cachecontrol.toHttpCacheControl()?.let { setCacheControl(it) }
        setUseLastModified(cache.isUseLastModified)
        return this
    }

    companion object {
        val IMMUTABLE: CacheControl = CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable()

        /**
         * Our own unversioned assets by directory under `static/`.
         * The hashed names of the root CSS files must also be permitted in SecurityConfig.
         */
        private val OWN_ASSETS = mapOf(
            "/" to listOf("style4.css", "flatpickr_custom.css", "tabulator_custom.css", "scanner.css", "tracker.css"),
            "/js/" to listOf("admin-script-4.js"),
        )

        /** `style4.css` -> `/style4<infix>.css` */
        private fun patterns(directory: String, files: List<String>, infix: String) = files
            .map { directory + it.substringBeforeLast('.') + infix + "." + it.substringAfterLast('.') }
            .toTypedArray()
    }
}
