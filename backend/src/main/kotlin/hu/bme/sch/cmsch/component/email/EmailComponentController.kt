package hu.bme.sch.cmsch.component.email

import hu.bme.sch.cmsch.component.ComponentApiBase
import hu.bme.sch.cmsch.component.app.ComponentApiServices
import hu.bme.sch.cmsch.service.ControlPermissions.PERMISSION_CONTROL_EMAILS
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/component/email")
@ConditionalOnBean(EmailComponent::class)
class EmailComponentController(
    services: ComponentApiServices,
    component: EmailComponent,
) : ComponentApiBase(
    services,
    EmailComponent::class.java,
    component,
    PERMISSION_CONTROL_EMAILS,
    "Emailek",
    "Emailek testreszabása",
)
