package hu.bme.sch.cmsch.component.proto

import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/proto")
@ConditionalOnBean(ProtoComponent::class)
class ProtoApiController(
    private val protoService: ProtoService
) {

    private val log = LoggerFactory.getLogger(javaClass)

    @GetMapping("/**")
    fun getProtoEntity(request: HttpServletRequest): ResponseEntity<String> {
        val dynamicPath = extractDynamicPath(request)
            ?: return ResponseEntity.notFound().build()

        val protoEntity = protoService.getProtoEntityByPath(dynamicPath)
        return if (protoEntity != null) {
            log.info(
                "Proto found with path {} response type {} code {}",
                dynamicPath, protoEntity.mimeType, protoEntity.statusCode
            )

            val headers = HttpHeaders()
            headers.set(HttpHeaders.CONTENT_TYPE, safeContentType(protoEntity.mimeType))
            headers.set("X-Content-Type-Options", "nosniff")
            headers.set("Content-Security-Policy", "sandbox; default-src 'none'")
            ResponseEntity.status(protoEntity.statusCode).headers(headers).body(protoEntity.responseValue)
        } else {
            log.info("No proto found with path {}, returning NOT_FOUND", dynamicPath)
            ResponseEntity.notFound().build()
        }
    }

    private fun safeContentType(mimeType: String): String {
        val baseType = mimeType.substringBefore(";").trim().lowercase()
        return if (baseType in ALLOWED_MIME_TYPES) mimeType else "text/plain"
    }

    private fun extractDynamicPath(request: HttpServletRequest): String? {
        return request.requestURI?.substring(request.contextPath.length + "/api/proto".length)
    }

    companion object {
        // Only passive types: anything renderable as an active document (HTML, SVG, ...) is served as text/plain
        val ALLOWED_MIME_TYPES = setOf("application/json", "text/plain", "application/xml", "text/csv")
    }

}
