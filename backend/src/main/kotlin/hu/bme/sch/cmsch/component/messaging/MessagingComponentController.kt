package hu.bme.sch.cmsch.component.messaging

import hu.bme.sch.cmsch.component.ComponentApiBase
import hu.bme.sch.cmsch.component.app.ComponentApiServices
import hu.bme.sch.cmsch.service.ControlPermissions
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/component/messaging")
@ConditionalOnBean(MessagingComponent::class)
class MessagingComponentController(
    services: ComponentApiServices,
    component: MessagingComponent,
) : ComponentApiBase(
    services,
    MessagingComponent::class.java,
    component,
    ControlPermissions.PERMISSION_SEND_MESSAGE,
    "Értesítések",
    "Értesítések beállítása",
)
