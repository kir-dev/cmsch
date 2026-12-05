package hu.bme.sch.cmsch.component.email

import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.config.StartupPropertyConfig
import hu.bme.sch.cmsch.service.AuditLogService
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.stereotype.Service
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.WebClientException

@Service
@ConditionalOnBean(EmailComponent::class)
class MailgunEmailProvider(
    private val emailComponent: EmailComponent,
    private val startupPropertyConfig: StartupPropertyConfig,
    private val auditLogService: AuditLogService
) : EmailProvider {

    private val log = LoggerFactory.getLogger(javaClass)

    val client = WebClient.builder()
        .baseUrl("https://api.eu.mailgun.net/v3/")
        .defaultHeaders { header -> header.setBasicAuth("api", startupPropertyConfig.mailgunToken) }
        .build()

    override fun sendTextEmail(responsible: CmschUser?, subject: String, content: String, to: List<String>) {
        if (!emailComponent.enableMailgun || !isDomainValid(responsible))
            return

        val formData = LinkedMultiValueMap<String, String>()
        formData.add("from", "${emailComponent.mailgunAccountName} <${emailComponent.mailgunEmailAccount}@${emailComponent.mailgunDomain}>")
        formData.put("to", to)
        formData.add("subject", subject)
        formData.add("text", content)

        val request = client.method(HttpMethod.POST)
            .uri { it.pathSegment(emailComponent.mailgunDomain, "messages").build() }
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .bodyValue(formData)

        retrieve(request, to, subject, responsible)
    }

    override fun sendHtmlEmail(responsible: CmschUser?, subject: String, content: String, to: List<String>) {
        if (!emailComponent.enableMailgun || !isDomainValid(responsible))
            return

        val formData = LinkedMultiValueMap<String, String>()
        formData.add("from", "${emailComponent.mailgunAccountName} <${emailComponent.mailgunEmailAccount}@${emailComponent.mailgunDomain}>")
        formData.put("to", to)
        formData.add("subject", subject)
        formData.add("html", content)

        val request = client.method(HttpMethod.POST)
            .uri { it.pathSegment(emailComponent.mailgunDomain, "messages").build() }
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .bodyValue(formData)

        retrieve(request, to, subject, responsible)
    }

    private fun isDomainValid(responsible: CmschUser?): Boolean {
        if (MAILGUN_DOMAIN_PATTERN.matches(emailComponent.mailgunDomain))
            return true

        val action = "Mailgun domain '${emailComponent.mailgunDomain}' is not a valid domain name, mail not sent"
        log.error(action)
        if (responsible != null) {
            auditLogService.error(responsible, "email", action)
        } else {
            auditLogService.system("email", action)
        }
        return false
    }

    private fun retrieve(
        request: WebClient.RequestHeadersSpec<*>,
        to: List<String>,
        subject: String,
        responsible: CmschUser?
    ) {
        // The body is never logged: it can contain password reset and confirmation links
        try {
            val response = request.retrieve().toEntity(String::class.java).block()

            val action = "Mail sent to:${to.size} recipient(s) subject:$subject status:'${response?.statusCode}'"
            log.info(action)
            if (responsible != null) {
                auditLogService.fine(responsible, "email", action)
            } else {
                auditLogService.system("email", action)
            }
        } catch (e: WebClientException) {
            val action = "Failed to send email exception:${e.message} to:${to.size} recipient(s) subject:'$subject'"
            log.error(action)
            if (responsible != null) {
                auditLogService.error(responsible, "email", action)
            } else {
                auditLogService.system("email", action)
            }
        }
    }

    companion object {
        private val MAILGUN_DOMAIN_PATTERN = Regex("^[A-Za-z0-9.-]+$")
    }

}
