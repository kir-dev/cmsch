package hu.bme.sch.cmsch.controller.admin

import hu.bme.sch.cmsch.service.AdminMenuService
import hu.bme.sch.cmsch.service.AuditLogService
import hu.bme.sch.cmsch.service.ImportService
import hu.bme.sch.cmsch.service.StorageService
import org.springframework.core.env.Environment
import org.springframework.stereotype.Component
import org.springframework.transaction.PlatformTransactionManager
import tools.jackson.databind.ObjectMapper

/**
 * The shared beans every entity page needs, bundled so that page subclasses take one constructor parameter
 * instead of seven.
 */
@Component
class EntityPageServices(
    val transactionManager: PlatformTransactionManager,
    val importService: ImportService,
    val adminMenuService: AdminMenuService,
    val storageService: StorageService,
    val auditLog: AuditLogService,
    val objectMapper: ObjectMapper,
    val env: Environment,
)
