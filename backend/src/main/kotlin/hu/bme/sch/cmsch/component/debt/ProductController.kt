package hu.bme.sch.cmsch.component.debt

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import hu.bme.sch.cmsch.controller.admin.OneDeepEntityPage
import hu.bme.sch.cmsch.controller.admin.calculateSearchSettings
import hu.bme.sch.cmsch.service.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/products")
@ConditionalOnBean(DebtComponent::class)
class ProductController(
    repo: ProductRepository,
    component: DebtComponent,
    services: EntityPageServices,
) : OneDeepEntityPage<ProductEntity>(
    "products",
    ProductEntity::class, ::ProductEntity,
    "Termék", "Termékek",
    "Az összes vásárolható termék kezelése. Az eladáshoz külön felület tartozik!",

    services,
    repo,
    component,

    showPermission =   StaffPermissions.PERMISSION_SHOW_PRODUCTS,
    createPermission = StaffPermissions.PERMISSION_CREATE_PRODUCTS,
    editPermission =   StaffPermissions.PERMISSION_EDIT_PRODUCTS,
    deletePermission = StaffPermissions.PERMISSION_DELETE_PRODUCTS,

    createEnabled = true,
    editEnabled   = true,
    deleteEnabled = true,

    adminMenuIcon = "inventory_2",

    searchSettings = calculateSearchSettings<ProductEntity>(false)
) {

    override fun onEntityPreSave(entity: ProductEntity, auth: Authentication): Boolean {
        // The min value of the form field is only checked by the browser
        return entity.price >= 1
    }

}
