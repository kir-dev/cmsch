package hu.bme.sch.cmsch.component.debt

import com.fasterxml.jackson.annotation.JsonView
import hu.bme.sch.cmsch.dto.FullDetails
import hu.bme.sch.cmsch.util.getUserOrNull
import hu.bme.sch.cmsch.util.isAvailableForRole
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api")
@ConditionalOnBean(DebtComponent::class)
class DebtApiController(
    private val debtService: DebtService,
    private val debtComponent: DebtComponent
) {

    @JsonView(FullDetails::class)
    @GetMapping("/debts")
    fun debts(auth: Authentication?): ResponseEntity<DebtsView> {
        val user = auth?.getUserOrNull()
            ?: return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build()

        if (!debtComponent.minRole.isAvailableForRole(user.role))
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build()

        return ResponseEntity.ok(DebtsView(
            debts = debtService.getDebtsForUser(user)
        ))
    }

}
