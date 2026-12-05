package hu.bme.sch.cmsch.component.admission

import hu.bme.sch.cmsch.component.bmejegy.BmejegyRecordEntity
import hu.bme.sch.cmsch.component.bmejegy.LegacyBmejegyService
import hu.bme.sch.cmsch.component.form.ResponseEntity
import hu.bme.sch.cmsch.component.form.ResponseRepository
import hu.bme.sch.cmsch.config.StartupPropertyConfig
import hu.bme.sch.cmsch.dto.ResolveRequest
import hu.bme.sch.cmsch.model.RoleType
import hu.bme.sch.cmsch.model.UserEntity
import hu.bme.sch.cmsch.repository.UserRepository
import hu.bme.sch.cmsch.service.AdminMenuService
import hu.bme.sch.cmsch.service.AuditLogService
import hu.bme.sch.cmsch.service.StaffPermissions
import hu.bme.sch.cmsch.service.UserService
import hu.bme.sch.cmsch.util.getUser
import hu.bme.sch.cmsch.util.permissionDenied
import hu.bme.sch.cmsch.util.transaction
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.*
import java.util.*
import kotlin.jvm.optionals.getOrNull

@Controller
@RequestMapping("/admin/admission")
@CrossOrigin(originPatterns = ["*"], allowedHeaders = ["*"], allowCredentials = "false")
@ConditionalOnBean(AdmissionComponent::class)
class AdmissionApiController(
    private val userService: UserService,
    private val userRepository: UserRepository,
    private val admissionComponent: AdmissionComponent,
    private val startupPropertyConfig: StartupPropertyConfig,
    private val legacyBmejegyService: Optional<LegacyBmejegyService>,
    private val auditLogService: AuditLogService,
    private val responseRepository: Optional<ResponseRepository>,
    private val admissionService: AdmissionService,
    private val transactionManager: PlatformTransactionManager,
    private val adminMenuService: AdminMenuService
) {

    private val log = LoggerFactory.getLogger(javaClass)

    @GetMapping("/")
    fun admission(model: Model, auth: Authentication): String =
        scannerPage(model, auth, "GET /admission", "/resolve")

    @GetMapping("/ticket")
    fun ticketAdmission(model: Model, auth: Authentication): String =
        scannerPage(model, auth, "GET /admission/ticket", "/ticket-resolve")

    @GetMapping("/form/{formId}")
    fun admissionForm(model: Model, auth: Authentication, @PathVariable formId: Int): String =
        scannerPage(model, auth, "GET /admission/form/${formId}", "/resolve/${formId}")

    /** The scanner page; [resolveUrl] is the endpoint (under /admin/admission) that the page sends the scanned ids to. */
    private fun scannerPage(model: Model, auth: Authentication, endpoint: String, resolveUrl: String): String {
        val user = auth.getUser()
        if (StaffPermissions.PERMISSION_VALIDATE_ADMISSION.validate(user).not()) {
            return permissionDenied(
                model, user, adminMenuService, auditLogService, admissionComponent.component,
                endpoint, StaffPermissions.PERMISSION_VALIDATE_ADMISSION.permissionString
            )
        }

        model.addAttribute("prefix", startupPropertyConfig.profileQrPrefix)
        model.addAttribute("resolveUrl", resolveUrl)
        return "admission"
    }

    @ResponseBody
    @PostMapping("/resolve")
    fun resolve(@RequestBody resolve: ResolveRequest, auth: Authentication): AdmissionResponse {
        requireValidatePermission(auth, "POST /admission/resolve")
        log.info("Resolving admission for: ${resolve.cmschId}")
        val admissionResponse = transactionManager.transaction(readOnly = true) {
            if (resolve.cmschId.startsWith(startupPropertyConfig.profileQrPrefix)) {
                userService.searchByCmschId(resolve.cmschId)
                    .map { mapUserByDetails(it) }
                    .orElse(
                        AdmissionResponse(
                            "NOT FOUND BY CMSCHID", "NOT FOUND BY CMSCH",
                            RoleType.GUEST, EntryRole.CANNOT_ATTEND, false
                        )
                    )
            } else if (legacyBmejegyService.isPresent) {
                val ticket = legacyBmejegyService.flatMap { it.findUserByVoucher(resolve.cmschId) }
                if (ticket.isEmpty) {
                    AdmissionResponse(
                        "NOT FOUND BY BMEJEGY", "NOT FOUND BY BMEJEGY",
                        RoleType.GUEST, EntryRole.CANNOT_ATTEND, false
                    )

                } else if (ticket.orElseThrow().matchedUserId > 0) {
                    mapTicketUser(userService.getByUserId(ticket.orElseThrow().matchedUserId), ticket.orElseThrow())

                } else {
                    mapTicket(ticket.orElseThrow())
                }
            } else {
                AdmissionResponse(
                    "NOT FOUND AT ALL", "NOT FOUND AT ALL",
                    RoleType.GUEST, EntryRole.CANNOT_ATTEND, false
                )
            }
        }
        admissionService.logEntryAttempt(admissionResponse, auth.getUser(), resolve.cmschId)
        return admissionResponse
    }

    @ResponseBody
    @PostMapping("/ticket-resolve")
    fun ticketResolve(@RequestBody resolve: ResolveRequest, auth: Authentication): AdmissionResponse {
        requireValidatePermission(auth, "POST /admission/ticket-resolve")
        val user = auth.getUser()
        log.info("Resolving ticket admission for: ${resolve.cmschId}")
        var additionalInfo = ""

        val admissionResponse = transactionManager.transaction(readOnly = true) {
            if (legacyBmejegyService.isPresent && admissionComponent.ticketAllowBmejegy) {
                val ticket = legacyBmejegyService.flatMap { it.findUserByVoucher(resolve.cmschId) }
                if (ticket.isEmpty) {
                    AdmissionResponse(
                        "NOT FOUND BY BMEJEGY", "NOT FOUND BY BMEJEGY",
                        RoleType.GUEST, EntryRole.CANNOT_ATTEND, false
                    )

                } else if (ticket.orElseThrow().matchedUserId > 0) {
                    additionalInfo = ticket.orElseThrow().item
                    mapTicketUser(
                        user = userService.getByUserId(ticket.orElseThrow().matchedUserId),
                        ticket = ticket.orElseThrow()
                    )

                } else {
                    additionalInfo = ticket.orElseThrow().item
                    mapTicket(ticket.orElseThrow())
                }
            } else {
                val ticket = admissionService.getTicketByQr(resolve.cmschId)
                if (ticket == null) {
                    AdmissionResponse(
                        "NOT FOUND BY TICKET", "NOT FOUND BY TICKET",
                        RoleType.GUEST, EntryRole.CANNOT_ATTEND, false
                    )

                } else {
                    val owner = userService.searchByCmschId(resolve.cmschId).getOrNull()
                    mapTicketUser(ticket = ticket, owner = owner, cmschId = resolve.cmschId)
                }
            }
        }
        admissionService.logEntryAttempt(admissionResponse, auth.getUser(), resolve.cmschId)
        if (admissionComponent.ticketShowEntryCount) {
            val count = admissionService.countEntries(resolve.cmschId)
            admissionResponse.groupName = if (count > 1) "NEM ELSŐ!!! (${count}.)" else "($count)"
        }
        admissionResponse.groupName += " $additionalInfo"

        return admissionResponse
    }

    @ResponseBody
    @PostMapping("/resolve/{formId}")
    fun resolveForm(
        @RequestBody resolve: ResolveRequest,
        @PathVariable formId: Int,
        auth: Authentication
    ): AdmissionResponse {
        requireValidatePermission(auth, "POST /admission/resolve/$formId")
        log.info("Resolving admission for: ${resolve.cmschId} by form: ${formId}")
        val admissionResponse = transactionManager.transaction(readOnly = true) {
            if (resolve.cmschId.startsWith(startupPropertyConfig.profileQrPrefix)) {
                return@transaction userService.searchByCmschId(resolve.cmschId)
                    .map { mapUserByForm(it, formId) }
                    .orElse(
                        AdmissionResponse(
                            groupName = "NOT FOUND BY CMSCHID", userName = "NOT FOUND BY CMSCH",
                            role = RoleType.GUEST, entryRole = EntryRole.CANNOT_ATTEND,
                            accessGranted = false, formId = formId
                        )
                    )
            }
            if (!resolve.cmschId.isBlank()) {
                val response = responseRepository.getOrNull()
                    ?.findTop1ByFormIdAndEntryTokenOrderByLineDesc(formId, resolve.cmschId)
                    ?.firstOrNull()
                if (response != null) {
                    val submitter = response.submitterUserId?.let { userRepository.findById(it).getOrNull() }
                    if (submitter != null && isBanned(submitter.cmschId, submitter.groupName)) {
                        return@transaction AdmissionResponse(
                            groupName = submitter.groupName,
                            userName = submitter.fullName,
                            role = submitter.role,
                            entryRole = EntryRole.BANNED,
                            accessGranted = false,
                            userEntity = submitter,
                            formId = formId,
                        )
                    }
                    return@transaction mapFormResponse(response, submitter, formId)
                }
            }

            return@transaction AdmissionResponse(
                groupName = "NOT FOUND AT ALL", userName = "NOT FOUND AT ALL",
                role = RoleType.GUEST, entryRole = EntryRole.CANNOT_ATTEND,
                accessGranted = false, formId = formId
            )
        }
        admissionService.logEntryAttempt(admissionResponse, auth.getUser(), resolve.cmschId)
        return admissionResponse
    }

    /** Throws "Insufficient permissions" without ADMISSION_VALIDATE, after writing an audit row. */
    private fun requireValidatePermission(auth: Authentication, endpoint: String) {
        val user = auth.getUser()
        if (!StaffPermissions.PERMISSION_VALIDATE_ADMISSION.validate(user)) {
            auditLogService.admin403(
                user, admissionComponent.component,
                endpoint, StaffPermissions.PERMISSION_VALIDATE_ADMISSION.permissionString
            )
            throw IllegalStateException("Insufficient permissions")
        }
    }

    // TODO: This implementation is created for GÓLYABÁL 2022. Generalize it in the future if needed.
    private fun mapTicket(ticket: BmejegyRecordEntity): AdmissionResponse {
        return AdmissionResponse(
            "NOT SYNCED : ${ticket.faculty.ifBlank { "KÜLSŐS" }}",
            "${ticket.fullName} @ ${ticket.photoId}",
            RoleType.BASIC,
            EntryRole.USER,
            true
        )
    }

    private fun mapTicketUser(user: UserEntity, ticket: BmejegyRecordEntity): AdmissionResponse {
        if (isBanned(user.cmschId, user.groupName))
            return AdmissionResponse(user.groupName, user.fullName, user.role, EntryRole.BANNED, false)

        val grants = mutableSetOf<EntryRole>()

        addGrantsByRole(user, grants)
        addGrantsByCmschId(user.cmschId.lowercase(), grants)
        addGrantsByGroup(user.groupName.lowercase(), grants)

        val grant = grants.maxByOrNull { it.value } ?: EntryRole.CANNOT_ATTEND
        log.info("Admission (with voucher) is ${if (grant.canAttend) "OK" else "DENIED"} for user '${user.fullName}' with group '${user.groupName}' as $grant")
        return AdmissionResponse(
            "${user.groupName} ${ticket.faculty.ifBlank { "KÜLSŐS" }}",
            "${ticket.fullName} @ ${ticket.photoId}",
            user.role, grant, grant.canAttend
        )
    }

    private fun mapTicketUser(ticket: TicketEntity, owner: UserEntity?, cmschId: String): AdmissionResponse {
        if (isBanned(owner?.cmschId ?: cmschId, owner?.groupName ?: ""))
            return AdmissionResponse(
                "JEGY", "${ticket.owner} @ ${ticket.email}",
                RoleType.BASIC, EntryRole.BANNED, false
            )
        log.info("Admission (with voucher ticket) is GRANTED for user '${ticket.owner}' with email '${ticket.email}' as ${ticket.grantType.name}")
        return AdmissionResponse(
            "JEGY", "${ticket.owner} @ ${ticket.email}",
            RoleType.BASIC, ticket.grantType, ticket.grantType.canAttend
        )
    }

    private fun mapUserByDetails(user: UserEntity): AdmissionResponse {
        if (isBanned(user.cmschId, user.groupName))
            return AdmissionResponse(
                groupName = user.groupName,
                userName = user.fullName,
                role = user.role,
                entryRole = EntryRole.BANNED,
                accessGranted = false,
                userEntity = user
            )

        val grants = mutableSetOf<EntryRole>()

        addGrantsByRole(user, grants)
        addGrantsByCmschId(user.cmschId.lowercase(), grants)
        addGrantsByGroup(user.groupName.lowercase(), grants)

        val grant = grants.maxByOrNull { it.value } ?: EntryRole.CANNOT_ATTEND
        log.info("Admission is ${if (grant.canAttend) "OK" else "DENIED"} for user '${user.fullName}' with group '${user.groupName}' as $grant")
        return AdmissionResponse(
            groupName = user.groupName,
            userName = user.fullName,
            role = user.role,
            entryRole = grant,
            accessGranted = grant.canAttend,
            userEntity = user
        )
    }

    private fun mapUserByForm(user: UserEntity, formId: Int): AdmissionResponse {
        if (isBanned(user.cmschId, user.groupName))
            return AdmissionResponse(
                groupName = user.groupName,
                userName = user.fullName,
                role = user.role,
                entryRole = EntryRole.BANNED,
                accessGranted = false,
                userEntity = user,
                formId = formId,
            )

        val responseRepository = responseRepository.getOrNull()
        if (responseRepository == null) {
            return AdmissionResponse(
                groupName = "FORMS NOT ENABLED",
                userName = "FORMS NOT ENABLED",
                role = RoleType.GUEST,
                entryRole = EntryRole.CANNOT_ATTEND,
                accessGranted = false,
                userEntity = user,
                formId = formId,
            )
        }

        val response = responseRepository.findByFormIdAndSubmitterUserId(formId, user.id).getOrNull()
        return mapFormResponse(response, user, formId)
    }

    private fun mapFormResponse(
        response: ResponseEntity?,
        user: UserEntity?,
        formId: Int
    ): AdmissionResponse {
        if (response == null) {
            return AdmissionResponse(
                groupName = "NOT FILLED",
                userName = "NOT FILLED",
                role = RoleType.GUEST,
                entryRole = EntryRole.CANNOT_ATTEND,
                accessGranted = false,
                userEntity = user,
                formId = formId
            )
        }
        if (admissionComponent.onlyAcceptApprovedForms && (!response.accepted || response.rejected)) {
            return AdmissionResponse(
                groupName = "FILLED, NOT ACCEPTED",
                userName = "FILLED, NOT ACCEPTED",
                role = RoleType.GUEST,
                entryRole = EntryRole.CANNOT_ATTEND,
                accessGranted = false,
                userEntity = user,
                formId = formId,
                responseId = response.id
            )
        }

        val grants = mutableSetOf<EntryRole>()
        grants.add(EntryRole.USER)

        if (user != null) {
            addGrantsByRole(user, grants)
            addGrantsByCmschId(user.cmschId.lowercase(), grants)
            addGrantsByGroup(user.groupName.lowercase(), grants)
        }

        val grant = grants.maxByOrNull { it.value } ?: EntryRole.CANNOT_ATTEND
        log.info(
            "Admission is {} for user '{}' with group '{}' as {}",
            if (grant.canAttend) "OK" else "DENIED", user?.fullName, user?.groupName, grant
        )

        val commentIfAnonymousFill = if (user == null) response.submission else ""
        return AdmissionResponse(
            groupName = user?.groupName ?: "",
            userName = user?.fullName ?: response.email,
            role = user?.role ?: RoleType.GUEST,
            entryRole = grant,
            accessGranted = grant.canAttend,
            userEntity = user,
            formId = formId,
            responseId = response.id,
            comment = commentIfAnonymousFill
        )
    }

    private fun parseList(value: String): Set<String> =
        value.split(',', '\n', ';').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

    private fun isBanned(cmschId: String, groupName: String): Boolean {
        if (cmschId.isNotEmpty() && parseList(admissionComponent.bannedUsers)
                .contains(cmschId.lowercase())
        ) {
            log.info("User $cmschId BANNED by user-ban-list")
            return true
        }
        if (groupName.isNotEmpty() && parseList(admissionComponent.bannedGroups)
                .contains(groupName.lowercase())
        ) {
            log.info("User $cmschId BANNED by group-ban-list for they group: $groupName")
            return true
        }
        return false
    }

    private fun addGrantsByCmschId(
        cmschId: String,
        grants: MutableSet<EntryRole>
    ) {
        if (cmschId.isEmpty())
            return

        if (parseList(admissionComponent.userUsers).contains(cmschId))
            grants.add(EntryRole.USER)

        if (parseList(admissionComponent.vipUsers).contains(cmschId))
            grants.add(EntryRole.VIP)

        if (parseList(admissionComponent.performerUsers).contains(cmschId))
            grants.add(EntryRole.PERFORMER)

        if (parseList(admissionComponent.organizerUsers).contains(cmschId))
            grants.add(EntryRole.ORGANIZER)

        if (parseList(admissionComponent.leadOrganizerUsers).contains(cmschId))
            grants.add(EntryRole.LEAD_ORGANIZER)
    }

    private fun addGrantsByGroup(
        groupName: String,
        grants: MutableSet<EntryRole>
    ) {
        if (groupName.isEmpty())
            return

        if (parseList(admissionComponent.userGroups).contains(groupName))
            grants.add(EntryRole.USER)

        if (parseList(admissionComponent.vipGroups).contains(groupName))
            grants.add(EntryRole.VIP)

        if (parseList(admissionComponent.performerGroups).contains(groupName))
            grants.add(EntryRole.PERFORMER)

        if (parseList(admissionComponent.organizerGroups).contains(groupName))
            grants.add(EntryRole.ORGANIZER)

        if (parseList(admissionComponent.leadOrganizerGroups).contains(groupName))
            grants.add(EntryRole.LEAD_ORGANIZER)
    }

    private fun addGrantsByRole(user: UserEntity, grants: MutableSet<EntryRole>) {
        if (user.role.value >= admissionComponent.grantUserTo.value) grants.add(EntryRole.USER)
        if (user.role.value >= admissionComponent.grantOrganizerTo.value) grants.add(EntryRole.ORGANIZER)
    }

}
