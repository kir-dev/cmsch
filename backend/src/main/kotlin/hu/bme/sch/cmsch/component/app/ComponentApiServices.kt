package hu.bme.sch.cmsch.component.app

import hu.bme.sch.cmsch.service.AdminMenuService
import hu.bme.sch.cmsch.service.AuditLogService
import hu.bme.sch.cmsch.service.StorageService
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Component

/**
 * The shared beans every component settings page needs, bundled so that settings page subclasses take one
 * constructor parameter instead of four.
 *
 * Conditional on [ApplicationComponent] like [MenuService], which it depends on. It lives next to [MenuService] so the
 * condition is evaluated in the same order.
 */
@Component
@ConditionalOnBean(ApplicationComponent::class)
class ComponentApiServices(
    val adminMenuService: AdminMenuService,
    val menuService: MenuService,
    val auditLogService: AuditLogService,
    val storageService: StorageService,
)
