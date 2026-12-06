package hu.bme.sch.cmsch.component.token

import hu.bme.sch.cmsch.admin.dashboard.DashboardComponent
import hu.bme.sch.cmsch.admin.dashboard.DashboardFormCard
import hu.bme.sch.cmsch.admin.dashboard.DashboardPage
import hu.bme.sch.cmsch.admin.dashboard.formElement
import hu.bme.sch.cmsch.component.app.ApplicationComponent
import hu.bme.sch.cmsch.component.form.FormElementType
import hu.bme.sch.cmsch.component.login.CmschUser
import hu.bme.sch.cmsch.service.AdminMenuService
import hu.bme.sch.cmsch.service.AuditLogService
import hu.bme.sch.cmsch.service.StaffPermissions
import hu.bme.sch.cmsch.service.TimeService
import hu.bme.sch.cmsch.util.getUser
import hu.bme.sch.cmsch.util.transaction
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import java.security.SecureRandom

private const val VIEW = "token-bulk-generate"

private const val NAMES = "names"
private const val LENGTH = "length"
private const val TYPE = "type"
private const val ICON = "icon"
private const val SCORE = "score"
private const val UNTIL_DATE = "until_date"

@Controller
@RequestMapping("/admin/control/$VIEW")
@ConditionalOnBean(TokenComponent::class)
class BulkTokenGeneratorDashboard(
    adminMenuService: AdminMenuService,
    auditLogService: AuditLogService,
    tokenComponent: TokenComponent,
    private val platformTransactionManager: PlatformTransactionManager,
    private val timeService: TimeService,
    private val tokenRepository: TokenRepository,
) : DashboardPage(
    view = VIEW,
    title = "Token generálás",
    description = "Egyben sok token generálása",
    wide = false,
    adminMenuService = adminMenuService,
    component = tokenComponent,
    auditLog = auditLogService,

    showPermission = StaffPermissions.PERMISSION_CREATE_TOKENS,
    adminMenuIcon = "qr_code_2_add",
    adminMenuPriority = 2
) {

    private val random = SecureRandom()
    private val supportedChars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".toCharArray()

    private val permissionCard = permissionCard()

    override fun getComponents(user: CmschUser, requestParams: Map<String, String>): List<DashboardComponent> {
        return listOf(
            downloadQr(),
            permissionCard,
        )
    }

    private fun downloadQr(): DashboardComponent {
        return DashboardFormCard(
            id = 2,
            wide = false,
            title = "QR kódok kigenerálása",
            description = "Az összes tokenből generál egy QR kódot, amit egy zipben le lehet tölteni.",
            content = listOf(
                formElement(
                    NAMES, "Nevek", FormElementType.LONG_TEXT,
                    note = "A különböző nevek soronként",
                    required = true,
                    defaultValue = "Első\nMásodik",
                ),
                formElement(
                    LENGTH, "Kódok hossza", FormElementType.SELECT,
                    values = "12,20,30,40",
                    note = "Ilyen hosszú az egyedi része a kódnak",
                    required = true,
                    defaultValue = "12",
                ),
                formElement(
                    TYPE, "Típus", FormElementType.TEXT,
                    note = "Ez az típus lesz beállítva",
                    required = true,
                    defaultValue = "default",
                ),
                formElement(
                    ICON, "Ikon", FormElementType.TEXT,
                    note = "Ez az ikon lesz beállítva",
                    required = true,
                    defaultValue = "stamp",
                ),
                formElement(
                    SCORE, "Pont érték", FormElementType.NUMBER,
                    note = "Ennyi pontot fog érni a QR kód",
                    required = true,
                    defaultValue = "1",
                ),
                formElement(
                    UNTIL_DATE, "Hány napig érhető el", FormElementType.NUMBER,
                    note = "Mostantól fogva hány egész napig legyen beolvasható",
                    required = true,
                    defaultValue = "7",
                ),
            ),
            buttonCaption = "Generálás",
            buttonIcon = "qr_code_2_add",
            action = "insert",
            method = "post",
        )
    }

    @PostMapping("/insert")
    fun downloadAndGenerateQrs(
        auth: Authentication,
        @RequestParam allRequestParams: Map<String, String>
    ): String {
        val user = auth.getUser()
        showPermission.requireFor(user)

        val names = allRequestParams.getOrDefault(NAMES, "").split("(\r\n|\r|\n)".toRegex())
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val length = allRequestParams.getOrDefault(LENGTH, "").trim().toIntOrNull() ?: 12
        val type =  allRequestParams.getOrDefault(TYPE, "").trim()
        val icon = allRequestParams.getOrDefault(ICON, "").trim()
        val score = allRequestParams.getOrDefault(SCORE, "").trim().toIntOrNull() ?: 1
        val dateUntil = allRequestParams.getOrDefault(UNTIL_DATE, "").trim().toIntOrNull() ?: 0

        val n = platformTransactionManager.transaction(readOnly = false) {
            val result = tokenRepository.saveAll(names.map {
                TokenEntity(
                    title = it,
                    icon = icon,
                    type = type,
                    score = score,
                    visible = true,
                    token = (0 ..< length).joinToString("") {
                        supportedChars[random.nextInt(supportedChars.size)].toString()
                    },
                    availableFrom = timeService.getTimeInSeconds(),
                    availableUntil = timeService.getTimeInSeconds() + (dateUntil * 24 * 60 * 60),
                )
            }.toMutableList())
            return@transaction result.count()
        }

        return dashboardPage(VIEW, 2, "${n}db token beszúrva")
    }

}
