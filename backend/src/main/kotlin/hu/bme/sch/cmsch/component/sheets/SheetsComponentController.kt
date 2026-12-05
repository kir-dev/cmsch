package hu.bme.sch.cmsch.component.sheets

import hu.bme.sch.cmsch.component.ComponentApiBase
import hu.bme.sch.cmsch.component.app.ComponentApiServices
import hu.bme.sch.cmsch.service.ControlPermissions.PERMISSION_CONTROL_SHEETS
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/component/sheets")
@ConditionalOnBean(SheetsComponent::class)
class SheetsComponentController(
    services: ComponentApiServices,
    component: SheetsComponent,
) : ComponentApiBase(
    services = services,
    componentClass = SheetsComponent::class.java,
    component = component,
    permissionToShow = PERMISSION_CONTROL_SHEETS,
    componentCategoryName = "Sheets (beta)",
    componentMenuName = "Sheets testreszabása",
)
