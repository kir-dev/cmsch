package hu.bme.sch.cmsch.addon.payment

import hu.bme.sch.cmsch.component.app.ApplicationComponent
import hu.bme.sch.cmsch.component.debt.DebtComponent
import hu.bme.sch.cmsch.component.debt.DebtDto
import hu.bme.sch.cmsch.component.debt.SoldProductRepository
import hu.bme.sch.cmsch.util.getUser
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping

@Controller
@ConditionalOnBooleanProperty(value = ["hu.bme.sch.cmsch.addon.load.payment"])
@ConditionalOnBean(DebtComponent::class)
class AddonPaymentController(
    private val debtsRepository: SoldProductRepository,
    private val applicationComponent: ApplicationComponent,
) {

    @GetMapping("/pay")
    fun profile(auth: Authentication, model: Model): String {
        val user = auth.getUser()

        model.addAttribute("user", user)
        model.addAttribute("siteName", applicationComponent.siteName)
        val debts = debtsRepository.findAllByOwnerId(user.id).map {
            DebtDto(
                it.product,
                it.price,
                it.sellerName,
                it.responsibleName,
                it.payed,
                it.shipped,
                it.log,
                it.materialIcon,
            )
        }
        model.addAttribute("debts", debts)
        model.addAttribute("sumDebts", debts.filter { !it.payed }.sumOf { it.price })
        return "addon/addonPayments"
    }

}
