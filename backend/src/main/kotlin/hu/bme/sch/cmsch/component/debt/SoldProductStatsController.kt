package hu.bme.sch.cmsch.component.debt

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.SimpleEntityPage
import hu.bme.sch.cmsch.service.StaffPermissions.PERMISSION_SHOW_SOLD_STATS
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/track-sold")
@ConditionalOnBean(DebtComponent::class)
class SoldProductStatsController(
    productRepository: SoldProductRepository,
    component: DebtComponent,
    services: EntityPageServices,
) : SimpleEntityPage<ProductGroupVirtualEntity>(
    "track-sold",
    ProductGroupVirtualEntity::class, ::ProductGroupVirtualEntity,
    "Eladott termékek", "Eladott termékek",
    "Az eladott termékek mennyiségei típusra rendezve",

    services,
    { productRepository.findAll()
        .groupBy { it.product }
        .map { ProductGroupVirtualEntity(0, it.key, it.value.size) } },

    permission = PERMISSION_SHOW_SOLD_STATS,

    component,

    adminMenuIcon = "receipt_long",
    adminMenuPriority = 5,
)
