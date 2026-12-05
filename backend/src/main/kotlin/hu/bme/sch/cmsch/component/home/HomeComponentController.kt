package hu.bme.sch.cmsch.component.home

import hu.bme.sch.cmsch.component.ComponentApiBase
import hu.bme.sch.cmsch.component.app.ComponentApiServices
import hu.bme.sch.cmsch.component.app.ApplicationComponent
import hu.bme.sch.cmsch.service.ControlPermissions
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/component/home")
@ConditionalOnBean(HomeComponent::class)
class HomeComponentController(
    services: ComponentApiServices,
    component: HomeComponent,
) : ComponentApiBase(
    services,
    HomeComponent::class.java,
    component,
    ControlPermissions.PERMISSION_CONTROL_HOME,
    insertComponentCategory = false,
    componentCategory = ApplicationComponent.CONTENT_CATEGORY,
    componentMenuName = "Kezdőlap",
    componentMenuPriority = 5,
    componentMenuIcon = "home",
)
