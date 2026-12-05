package hu.bme.sch.cmsch.component.countdown

import hu.bme.sch.cmsch.component.ComponentApiBase
import hu.bme.sch.cmsch.component.app.ComponentApiServices
import hu.bme.sch.cmsch.component.app.ApplicationComponent
import hu.bme.sch.cmsch.service.ControlPermissions.PERMISSION_CONTROL_COUNTDOWN
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/component/countdown")
@ConditionalOnBean(CountdownComponent::class)
class CountdownComponentController(
    services: ComponentApiServices,
    component: CountdownComponent,
) : ComponentApiBase(
    services,
    CountdownComponent::class.java,
    component,
    PERMISSION_CONTROL_COUNTDOWN,
    componentMenuName = "Visszaszámlálás",
    componentMenuIcon = "alarm",
    insertComponentCategory = false,
    componentCategory = ApplicationComponent.FUNCTIONALITIES_CATEGORY,
    componentMenuPriority = 20,
)
