package hu.bme.sch.cmsch.config

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.web.servlet.config.annotation.CorsRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@Configuration
class WebMvcConfig(
    @param:Value("\${cmsch.frontend.production-url}") private val productionUrl: String,
    @param:Value("\${cmsch.backend.allowed-origin-patterns}") private val allowedOrigins: List<String>
) : WebMvcConfigurer {

    override fun addCorsMappings(registry: CorsRegistry) {
        // Only the frontend's API calls and the web manifest are cross-origin; never the admin UI
        listOf("/api/**", "/manifest/**").forEach { path ->
            registry.addMapping(path)
                .allowCredentials(true)
                .allowedOriginPatterns(*allowedOrigins.toTypedArray(), productionUrl)
                .allowedMethods(*HttpMethod.values().map(HttpMethod::name).toTypedArray())
        }
    }
}
