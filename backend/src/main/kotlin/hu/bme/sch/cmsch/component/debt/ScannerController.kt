package hu.bme.sch.cmsch.component.debt

import hu.bme.sch.cmsch.config.StartupPropertyConfig
import hu.bme.sch.cmsch.dto.ResolveRequest
import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.service.AdminMenuService
import hu.bme.sch.cmsch.service.AuditLogService
import hu.bme.sch.cmsch.service.PermissionValidator
import hu.bme.sch.cmsch.service.StaffPermissions.PERMISSION_SELL_ANY_PRODUCT
import hu.bme.sch.cmsch.service.StaffPermissions.PERMISSION_SELL_FOOD
import hu.bme.sch.cmsch.service.StaffPermissions.PERMISSION_SELL_MERCH
import hu.bme.sch.cmsch.service.UserService
import hu.bme.sch.cmsch.util.getUser
import hu.bme.sch.cmsch.util.getUserOrNull
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.*
import kotlin.jvm.optionals.getOrNull

@Controller
@RequestMapping("/admin/sell")
@CrossOrigin(originPatterns = ["*"], allowedHeaders = ["*"], allowCredentials = "false")
@ConditionalOnBean(DebtComponent::class)
class ScannerController(
    private val userService: UserService,
    private val productService: ProductService,
    private val startupPropertyConfig: StartupPropertyConfig,
    private val adminMenuService: AdminMenuService,
    private val auditLog: AuditLogService,
    private val component: DebtComponent
) {

    private val log = LoggerFactory.getLogger(javaClass)

    @GetMapping("/{id}")
    fun sell(@PathVariable id: Int, model: Model, auth: Authentication): String {
        val user = auth.getUser()
        val product = productService.getProductById(id)
        if (!canSell(user, product.getOrNull())) {
            val permission = sellPermissionFor(product.getOrNull())
            adminMenuService.addPartsForMenu(user, model)
            model.addAttribute("permission", permission.permissionString)
            model.addAttribute("user", user)
            auditLog.admin403(user, component.component, "GET /sell/$id", permission.permissionString)
            return "admin403"
        }

        model.addAttribute("itemName", product.map { it.name }.orElse("Hibás termék azonosító"))
        model.addAttribute("itemPrice", "${product.map { it.price }.orElse(0)} JMF")
        model.addAttribute("itemId", id)
        model.addAttribute("prefix", startupPropertyConfig.profileQrPrefix)
        return "scanner"
    }

    @ResponseBody
    @PostMapping("/resolve")
    fun resolve(@RequestBody resolve: ResolveRequest, auth: Authentication): ResponseEntity<String> {
        val user = auth.getUser()
        if (SELL_PERMISSIONS.none { it.validate(user) }) {
            auditLog.admin403(user, component.component, "POST /sell/resolve",
                SELL_PERMISSIONS.joinToString(" or ") { it.permissionString })
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(SellStatus.INVALID_PERMISSIONS.name)
        }

        log.info("Scanning ${resolve.cmschId}")
        return ResponseEntity.ok(userService.searchByCmschId(resolve.cmschId)
                .map { it.fullName }
                .orElse("Not Found"))
    }

    @ResponseBody
    @PostMapping("/buy-neptun")
    fun buyNeptun(
        @RequestBody buyRequest: NeptunBuyRequest,
        auth: Authentication
    ): SellStatus {
        val user = auth.getUserOrNull() ?: return SellStatus.INVALID_PERMISSIONS
        if (!checkSellPermission(user, buyRequest.productId, "POST /sell/buy-neptun"))
            return SellStatus.INVALID_PERMISSIONS
        log.info("Selling ${buyRequest.productId} to ${buyRequest.neptun} by ${user.userName}")
        val status = productService.sellProductByNeptun(buyRequest.productId, user, buyRequest.neptun.uppercase())
        auditSale(user, status, buyRequest.productId, "neptun: ${buyRequest.neptun.uppercase()}")
        return status
    }

    @ResponseBody
    @PostMapping("/buy-cmschid")
    fun buyNeptun(
        @RequestBody buyRequest: CmschIdBuyRequest,
        auth: Authentication
    ): SellStatus {
        val user = auth.getUserOrNull() ?: return SellStatus.INVALID_PERMISSIONS
        if (!checkSellPermission(user, buyRequest.productId, "POST /sell/buy-cmschid"))
            return SellStatus.INVALID_PERMISSIONS
        log.info("Selling ${buyRequest.productId} to ${buyRequest.cmschId} by ${user.userName}")
        val status = productService.sellProductByCmschId(buyRequest.productId, user, buyRequest.cmschId)
        auditSale(user, status, buyRequest.productId, "cmschId: ${buyRequest.cmschId}")
        return status
    }

    private fun checkSellPermission(user: CmschUser, productId: Int, endpoint: String): Boolean {
        val product = productService.getProductById(productId).getOrNull()
        if (canSell(user, product))
            return true
        auditLog.admin403(user, component.component, endpoint, sellPermissionFor(product).permissionString)
        return false
    }

    private fun auditSale(user: CmschUser, status: SellStatus, productId: Int, buyer: String) {
        if (status == SellStatus.SOLD)
            auditLog.create(user, component.component, "sold product $productId to $buyer")
    }

    /**
     * Same mapping as the sell list pages: SELL_ANY_PRODUCT lists every product,
     * SELL_FOOD only food and SELL_MERCH only merch.
     */
    private fun sellPermissionFor(product: ProductEntity?): PermissionValidator = when (product?.type) {
        ProductType.FOOD -> PERMISSION_SELL_FOOD
        ProductType.MERCH -> PERMISSION_SELL_MERCH
        else -> PERMISSION_SELL_ANY_PRODUCT
    }

    private fun canSell(user: CmschUser, product: ProductEntity?): Boolean =
        PERMISSION_SELL_ANY_PRODUCT.validate(user) || sellPermissionFor(product).validate(user)

    companion object {
        private val SELL_PERMISSIONS = listOf(PERMISSION_SELL_ANY_PRODUCT, PERMISSION_SELL_FOOD, PERMISSION_SELL_MERCH)
    }
}
