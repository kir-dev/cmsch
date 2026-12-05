package hu.bme.sch.cmsch.component.pushnotification

import hu.bme.sch.cmsch.component.ComponentApiBase
import hu.bme.sch.cmsch.component.app.ComponentApiServices
import hu.bme.sch.cmsch.service.ControlPermissions
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/component/pushnotification")
@ConditionalOnBean(PushNotificationComponent::class)
class PushNotificationComponentController(
    services: ComponentApiServices,
    component: PushNotificationComponent,
) : ComponentApiBase(
    services,
    PushNotificationComponent::class.java,
    component,
    ControlPermissions.PERMISSION_SEND_NOTIFICATIONS,
    "Push Értesítések",
    "Push Értesítések beállítása",
)
