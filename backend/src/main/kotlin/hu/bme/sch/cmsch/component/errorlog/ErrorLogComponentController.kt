package hu.bme.sch.cmsch.component.errorlog

import hu.bme.sch.cmsch.component.ComponentApiBase
import hu.bme.sch.cmsch.component.app.ComponentApiServices
import hu.bme.sch.cmsch.service.ControlPermissions.PERMISSION_CONTROL_ERROR_LOG
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/component/errorlog")
@ConditionalOnBean(ErrorLogComponent::class)
class ErrorLogComponentController(
    services: ComponentApiServices,
    component: ErrorLogComponent,
) : ComponentApiBase(
    services,
    ErrorLogComponent::class.java,
    component,
    PERMISSION_CONTROL_ERROR_LOG,
    "Kliens hibaüzenetek",
    "Kliens hibaüzenetek testreszabása",
)
