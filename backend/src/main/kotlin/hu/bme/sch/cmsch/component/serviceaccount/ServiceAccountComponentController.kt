package hu.bme.sch.cmsch.component.serviceaccount

import hu.bme.sch.cmsch.component.ComponentApiBase
import hu.bme.sch.cmsch.component.app.ComponentApiServices
import hu.bme.sch.cmsch.service.ImplicitPermissions
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/component/service-accounts")
@ConditionalOnBean(ServiceAccountComponent::class)
class ServiceAccountComponentController(
    services: ComponentApiServices,
    component: ServiceAccountComponent,
) : ComponentApiBase(
    services,
    ServiceAccountComponent::class.java,
    component,
    ImplicitPermissions.PERMISSION_NOBODY,
    "Service Account",
    "Service Accountok testreszabása",
)
