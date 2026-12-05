package hu.bme.sch.cmsch.config

import com.fasterxml.jackson.annotation.JsonInclude
import jakarta.annotation.PostConstruct
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.convert.TypeDescriptor
import org.springframework.core.convert.converter.GenericConverter
import org.springframework.resilience.annotation.EnableResilientMethods
import org.springframework.scheduling.annotation.EnableAsync
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.security.oauth2.core.converter.ClaimConversionService
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.kotlinModule
import java.net.URI
import java.net.URL
import java.util.*

@Configuration
@EnableScheduling
@EnableAsync
@EnableResilientMethods
class AppConfig {

    @Bean
    fun objectMapper(): ObjectMapper {
        return JsonMapper.builder()
            .addModule(kotlinModule { })
            .changeDefaultPropertyInclusion { it.withValueInclusion(JsonInclude.Include.NON_NULL) }
            .build()
    }

    // Turns a scheme-less `iss` claim (e.g. Google's "accounts.google.com") into a URL
    @PostConstruct
    fun registerIssuerConverter() {
        ClaimConversionService.getSharedInstance().addConverter(object : GenericConverter {
            override fun convert(source: Any?, sourceType: TypeDescriptor, targetType: TypeDescriptor): Any? {
                if (source == null) {
                    return null
                }
                if (source is URL) {
                    return source
                }
                try {
                    val issuer = source.toString()
                    return URI(if (issuer.contains("://")) issuer else "https://$issuer").toURL()
                } catch (_: Exception) {
                    // Ignore
                }
                return null
            }

            override fun getConvertibleTypes(): MutableSet<GenericConverter.ConvertiblePair>? {
                return Collections.singleton(GenericConverter.ConvertiblePair(Any::class.java, URL::class.java))
            }
        })
    }

}
