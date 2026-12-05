package hu.bme.sch.cmsch.component.debt

import hu.bme.sch.cmsch.controller.admin.ControlAction
import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.SimpleEntityPage
import hu.bme.sch.cmsch.service.PermissionValidator
import hu.bme.sch.cmsch.service.StaffPermissions.PERMISSION_SELL_ANY_PRODUCT
import hu.bme.sch.cmsch.service.StaffPermissions.PERMISSION_SELL_FOOD
import hu.bme.sch.cmsch.service.StaffPermissions.PERMISSION_SELL_MERCH
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping

private const val DESCRIPTION = "Válassz terméket az eladáshoz"

/** A product list whose only action opens the selling page of the product. */
abstract class SellPageBase(
    view: String,
    title: String,
    permission: PermissionValidator,
    icon: String,
    priority: Int,
    dataSource: () -> Iterable<ProductEntity>,
    component: DebtComponent,
    services: EntityPageServices,
) : SimpleEntityPage<ProductEntity>(
    view,
    ProductEntity::class, ::ProductEntity,
    title, title,
    DESCRIPTION,

    services,
    { _ -> dataSource() },

    permission = permission,

    component,

    adminMenuIcon = icon,
    adminMenuPriority = priority,

    controlActions = mutableListOf(
        ControlAction(
            "Árusít",
            "sell/{id}",
            "sell",
            permission,
            100,
            false,
            "Árusító oldal megnyitása"
        )
    )
) {

    @GetMapping("/sell/{id}")
    fun redirectSelling(@PathVariable id: String): String {
        return "redirect:/admin/sell/$id"
    }

}

@Controller
@RequestMapping("/admin/control/sell-products")
@ConditionalOnBean(DebtComponent::class)
class SellProductsController(productService: ProductService, component: DebtComponent, services: EntityPageServices) :
    SellPageBase(
        "sell-products", "Termék árusítás", PERMISSION_SELL_ANY_PRODUCT, "point_of_sale", 2,
        productService::getAllProducts, component, services,
    )

@Controller
@RequestMapping("/admin/control/sell-food")
@ConditionalOnBean(DebtComponent::class)
class SellFoodController(productService: ProductService, component: DebtComponent, services: EntityPageServices) :
    SellPageBase(
        "sell-food", "Étel árusítás", PERMISSION_SELL_FOOD, "restaurant", 3,
        productService::getAllFoods, component, services,
    )

@Controller
@RequestMapping("/admin/control/sell-merch")
@ConditionalOnBean(DebtComponent::class)
class SellMerchController(productService: ProductService, component: DebtComponent, services: EntityPageServices) :
    SellPageBase(
        "sell-merch", "Merch árusítás", PERMISSION_SELL_MERCH, "sell", 4,
        productService::getAllMerch, component, services,
    )
