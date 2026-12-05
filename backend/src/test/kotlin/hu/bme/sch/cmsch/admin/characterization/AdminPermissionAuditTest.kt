package hu.bme.sch.cmsch.admin.characterization

import hu.bme.sch.cmsch.component.debt.ProductEntity
import hu.bme.sch.cmsch.component.debt.ProductRepository
import hu.bme.sch.cmsch.component.debt.ProductType
import hu.bme.sch.cmsch.component.debt.SoldProductEntity
import hu.bme.sch.cmsch.component.debt.SoldProductRepository
import hu.bme.sch.cmsch.component.form.ResponseEntity
import hu.bme.sch.cmsch.component.form.ResponseRepository
import hu.bme.sch.cmsch.component.login.CmschUserPrincipal
import hu.bme.sch.cmsch.component.news.NewsComponent
import hu.bme.sch.cmsch.component.news.NewsEntity
import hu.bme.sch.cmsch.component.news.NewsRepository
import hu.bme.sch.cmsch.component.riddle.RiddleComponent
import hu.bme.sch.cmsch.component.support.SupportThreadEntity
import hu.bme.sch.cmsch.component.support.SupportThreadRepository
import hu.bme.sch.cmsch.component.support.SupportThreadStatus
import hu.bme.sch.cmsch.model.PermissionGroupEntity
import hu.bme.sch.cmsch.model.RoleType
import hu.bme.sch.cmsch.repository.GroupRepository
import hu.bme.sch.cmsch.repository.PermissionGroupRepository
import hu.bme.sch.cmsch.service.ControlPermissions
import hu.bme.sch.cmsch.service.StaffPermissions
import hu.bme.sch.cmsch.setting.MutableSetting
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.function.Executable
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.web.servlet.MvcResult
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import java.net.InetSocketAddress

/**
 * V4: pins the permission checks and the exact audit log rows of the admin actions the refactor touches
 * (see docs/admin-refactor/02-plan.md). The expectations describe today's behaviour, known bugs included
 * (bug ids from docs/admin-refactor/bugs.md are noted next to them); a refactor must keep them unchanged.
 *
 * Every test creates the entities it changes, so the tests do not depend on each other's order.
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AdminPermissionAuditTest : AdminTestSupport() {

    @Autowired
    lateinit var newsRepository: NewsRepository

    @Autowired
    lateinit var newsComponent: NewsComponent

    @Autowired
    lateinit var productRepository: ProductRepository

    @Autowired
    lateinit var soldProductRepository: SoldProductRepository

    @Autowired
    lateinit var groupRepository: GroupRepository

    @Autowired
    lateinit var riddleComponent: RiddleComponent

    @Autowired
    lateinit var supportThreadRepository: SupportThreadRepository

    @Autowired
    lateinit var responseRepository: ResponseRepository

    @Autowired
    lateinit var permissionGroupRepository: PermissionGroupRepository

    // ---------------------------------------------------------------- news entity page: superuser

    @Test
    fun newsCreateAsSuperuser() {
        val title = "V4 create superuser"
        val outcome = perform(superuser, newsForm(multipart(NEWS + "/create"), title, "v4-create-superuser"))

        val created = newsByTitle(title)
        checkAll(
            { assertRedirect(outcome, NEWS) },
            { assertEquals(1, created.size, "created rows") },
            { assertEquals("v4-create-superuser", created.firstOrNull()?.url) },
            {
                assertAudit(
                    outcome,
                    "CREATE | news | ${actor(superuser)} | ${newValues(title, "v4-create-superuser")}",
                )
            },
        )
    }

    @Test
    fun newsEditAsSuperuser() {
        val id = createNews("V4 edit superuser before").id
        val page = perform(superuser, get("$NEWS/edit/$id"))
        val outcome = perform(superuser, newsForm(multipart("$NEWS/edit/$id"), "V4 edit superuser after", "v4-edited"))

        val edited = newsRepository.findById(id).orElseThrow()
        checkAll(
            { assertView(page, "details") },
            { assertEquals(true, page.model("editMode")) },
            { assertAudit(page) },
            { assertRedirect(outcome, NEWS) },
            { assertEquals("V4 edit superuser after", edited.title) },
            { assertEquals("v4-edited", edited.url) },
            {
                assertAudit(
                    outcome,
                    "EDIT | news | ${actor(superuser)} | ${newValues("V4 edit superuser after", "v4-edited")}",
                )
            },
        )
    }

    @Test
    fun newsDuplicateAsSuperuser() {
        val source = createNews("V4 duplicate source")
        val page = perform(superuser, get("$NEWS/duplicate/${source.id}"))
        // The duplicate form posts to /create like the create form does
        val outcome = perform(superuser, newsForm(multipart("$NEWS/create"), "V4 duplicate source", "v4-duplicate"))

        val copies = newsByTitle("V4 duplicate source")
        checkAll(
            { assertView(page, "details") },
            { assertEquals(true, page.model("duplicateMode")) },
            { assertEquals(source.id, (page.model("data") as NewsEntity?)?.id) },
            { assertAudit(page) },
            { assertRedirect(outcome, NEWS) },
            { assertEquals(2, copies.size, "source and copy") },
            {
                assertAudit(
                    outcome,
                    "CREATE | news | ${actor(superuser)} | ${newValues("V4 duplicate source", "v4-duplicate")}",
                )
            },
        )
    }

    @Test
    fun newsDeleteAsSuperuser() {
        val id = createNews("V4 delete superuser").id
        val confirm = perform(superuser, get("$NEWS/delete/$id"))
        val outcome = perform(superuser, post("$NEWS/delete/$id"))

        checkAll(
            { assertView(confirm, "delete") },
            { assertEquals("id = $id, title = V4 delete superuser", confirm.model("item")) },
            { assertAudit(confirm) },
            { assertRedirect(outcome, NEWS) },
            { assertFalse(newsRepository.existsById(id), "deleted") },
            { assertAudit(outcome, "DELETE | news | ${actor(superuser)} | delete $id id = $id, title = V4 delete superuser") },
        )
    }

    /** B8 (fixed): a missing id renders admin404 instead of redirecting. */
    @Test
    fun newsDeleteMissingIdAsSuperuserIsNotFound() {
        val outcome = perform(superuser, post("$NEWS/delete/987654"))
        checkAll(
            { assertView(outcome, "admin404") },
            { assertAudit(outcome) },
        )
    }

    // ---------------------------------------------------------------- news entity page: limited staff

    @Test
    fun newsShowCreateEditAsLimitedStaff() {
        val id = createNews("V4 limited before").id
        val overview = perform(staffLimited, get(NEWS))
        val show = perform(staffLimited, get("$NEWS/show/$id"))
        val create = perform(staffLimited, newsForm(multipart("$NEWS/create"), "V4 limited created", "v4-limited-created"))
        val edit = perform(staffLimited, newsForm(multipart("$NEWS/edit/$id"), "V4 limited after", "v4-limited-after"))

        checkAll(
            { assertView(overview, "overview4") },
            { assertAudit(overview) },
            { assertView(show, "details") },
            { assertEquals(true, show.model("readOnly")) },
            { assertAudit(show) },
            { assertRedirect(create, NEWS) },
            { assertEquals(1, newsByTitle("V4 limited created").size) },
            {
                assertAudit(
                    create,
                    "CREATE | news | ${actor(staffLimited)} | ${newValues("V4 limited created", "v4-limited-created")}",
                )
            },
            { assertRedirect(edit, NEWS) },
            { assertEquals("V4 limited after", newsRepository.findById(id).orElseThrow().title) },
            {
                assertAudit(
                    edit,
                    "EDIT | news | ${actor(staffLimited)} | ${newValues("V4 limited after", "v4-limited-after")}",
                )
            },
        )
    }

    @Test
    fun newsDeleteDeniedForLimitedStaff() {
        val id = createNews("V4 limited delete").id
        val confirm = perform(staffLimited, get("$NEWS/delete/$id"))
        val outcome = perform(staffLimited, post("$NEWS/delete/$id"))
        val purge = perform(staffLimited, get("$NEWS/purge"))

        checkAll(
            { assertDenied(confirm, "NEWS_DELETE") },
            {
                assertAudit(
                    confirm,
                    "UNAUTH | news | ${actor(staffLimited)} | Unauthorized request to GET /news/delete/$id, required permission: NEWS_DELETE",
                )
            },
            { assertDenied(outcome, "NEWS_DELETE") },
            {
                assertAudit(
                    outcome,
                    "UNAUTH | news | ${actor(staffLimited)} | Unauthorized request to POST /news/delete/$id, required permission: NEWS_DELETE",
                )
            },
            { assertTrue(newsRepository.existsById(id), "not deleted") },
            { assertDenied(purge, "NEWS_DELETE") },
            {
                assertAudit(
                    purge,
                    "UNAUTH | news | ${actor(staffLimited)} | Unauthorized request to GET /news/purge, required permission: NEWS_DELETE",
                )
            },
        )
    }

    // ---------------------------------------------------------------- news entity page: staff without permissions

    @Test
    fun newsActionsDeniedForStaffWithoutPermissions() {
        val entity = createNews("V4 none")
        val id = entity.id
        val user = actor(staffNone)
        val countBefore = newsRepository.count()

        val overview = perform(staffNone, get(NEWS))
        val show = perform(staffNone, get("$NEWS/show/$id"))
        val createPage = perform(staffNone, get("$NEWS/create"))
        val create = perform(staffNone, newsForm(multipart("$NEWS/create"), "V4 none created", "v4-none-created"))
        val editPage = perform(staffNone, get("$NEWS/edit/$id"))
        val edit = perform(staffNone, newsForm(multipart("$NEWS/edit/$id"), "V4 none edited", "v4-none-edited"))
        val duplicate = perform(staffNone, get("$NEWS/duplicate/$id"))
        val deletePage = perform(staffNone, get("$NEWS/delete/$id"))
        val delete = perform(staffNone, post("$NEWS/delete/$id"))

        checkAll(
            { assertDenied(overview, "NEWS_SHOW") },
            { assertAudit(overview, "UNAUTH | news | $user | Unauthorized request to GET /news, required permission: NEWS_SHOW") },
            { assertDenied(show, "NEWS_SHOW") },
            { assertAudit(show, "UNAUTH | news | $user | Unauthorized request to GET /news/show/$id, required permission: NEWS_SHOW") },
            { assertDenied(createPage, "NEWS_CREATE") },
            { assertAudit(createPage, "UNAUTH | news | $user | Unauthorized request to GET /news/create, required permission: NEWS_CREATE") },
            { assertDenied(create, "NEWS_CREATE") },
            { assertAudit(create, "UNAUTH | news | $user | Unauthorized request to POST /news/create, required permission: NEWS_CREATE") },
            { assertDenied(editPage, "NEWS_EDIT") },
            { assertAudit(editPage, "UNAUTH | news | $user | Unauthorized request to GET /news/edit/$id, required permission: NEWS_EDIT") },
            { assertDenied(edit, "NEWS_EDIT") },
            { assertAudit(edit, "UNAUTH | news | $user | Unauthorized request to POST /news/edit/$id, required permission: NEWS_EDIT") },
            { assertDenied(duplicate, "NEWS_CREATE") },
            { assertAudit(duplicate, "UNAUTH | news | $user | Unauthorized request to GET /news/duplicate/$id, required permission: NEWS_CREATE") },
            { assertDenied(deletePage, "NEWS_DELETE") },
            { assertAudit(deletePage, "UNAUTH | news | $user | Unauthorized request to GET /news/delete/$id, required permission: NEWS_DELETE") },
            { assertDenied(delete, "NEWS_DELETE") },
            { assertAudit(delete, "UNAUTH | news | $user | Unauthorized request to POST /news/delete/$id, required permission: NEWS_DELETE") },
            { assertEquals(countBefore, newsRepository.count(), "no rows created or deleted") },
            { assertEquals(entity, newsRepository.findById(id).orElseThrow(), "same id") },
            { assertEquals("V4 none", newsRepository.findById(id).orElseThrow().title, "not edited") },
        )
    }

    /** C21 (fixed): `GET /duplicate` needs both the create and the show permission. */
    @Test
    fun newsDuplicatePageDeniedWithShowPermissionOnly() {
        val showOnly = persona("news-show-only", RoleType.STAFF, listOf(StaffPermissions.PERMISSION_SHOW_NEWS.permissionString))
        val id = createNews("V4 show only").id
        val page = perform(showOnly, get("$NEWS/duplicate/$id"))
        val create = perform(showOnly, newsForm(multipart("$NEWS/create"), "V4 show only copy", "v4-show-only-copy"))

        checkAll(
            { assertDenied(page, "NEWS_CREATE") },
            {
                assertAudit(
                    page,
                    "UNAUTH | news | ${actor(showOnly)} | Unauthorized request to GET /news/duplicate/$id, required permission: NEWS_CREATE",
                )
            },
            { assertDenied(create, "NEWS_CREATE") },
            {
                assertAudit(
                    create,
                    "UNAUTH | news | ${actor(showOnly)} | Unauthorized request to POST /news/create, required permission: NEWS_CREATE",
                )
            },
            { assertEquals(0, newsByTitle("V4 show only copy").size) },
        )
    }

    @Test
    fun newsDuplicatePageDeniedWithCreatePermissionOnly() {
        val createOnly = persona("news-create-only", RoleType.STAFF, listOf(StaffPermissions.PERMISSION_CREATE_NEWS.permissionString))
        val id = createNews("V4 create only").id
        val page = perform(createOnly, get("$NEWS/duplicate/$id"))

        checkAll(
            // C21: create without show is denied as well, and the missing show permission is audited
            { assertDenied(page, "NEWS_SHOW") },
            {
                assertAudit(
                    page,
                    "UNAUTH | news | ${actor(createOnly)} | Unauthorized request to GET /news/duplicate/$id, required permission: NEWS_SHOW",
                )
            },
        )
    }

    // ---------------------------------------------------------------- B11: resource page and CSV import

    @Test
    fun newsResourceAuditsTheMissingPermission() {
        val createOnly = persona("news-create-only", RoleType.STAFF, listOf(StaffPermissions.PERMISSION_CREATE_NEWS.permissionString))
        val showOnly = persona("news-show-only", RoleType.STAFF, listOf(StaffPermissions.PERMISSION_SHOW_NEWS.permissionString))
        val withoutShow = perform(createOnly, get("$NEWS/resource"))
        val withoutCreate = perform(showOnly, get("$NEWS/resource"))
        val allowed = perform(staffLimited, get("$NEWS/resource"))

        checkAll(
            { assertDenied(withoutShow, "NEWS_SHOW") },
            {
                assertAudit(
                    withoutShow,
                    "UNAUTH | news | ${actor(createOnly)} | Unauthorized request to GET /news/resource, required permission: NEWS_SHOW",
                )
            },
            { assertDenied(withoutCreate, "NEWS_CREATE") },
            {
                assertAudit(
                    withoutCreate,
                    "UNAUTH | news | ${actor(showOnly)} | Unauthorized request to GET /news/resource, required permission: NEWS_CREATE",
                )
            },
            { assertView(allowed, "resource") },
            { assertAudit(allowed) },
        )
    }

    @Test
    fun newsCsvImportRequiresShowPermission() {
        val createOnly = persona("news-create-only", RoleType.STAFF, listOf(StaffPermissions.PERMISSION_CREATE_NEWS.permissionString))
        val import = perform(createOnly, csvUpload("$EXPORT_HEADER\nbrief,content,false,STAFF,0,V4 import without show,v4-import-without-show,true\n"))

        checkAll(
            { assertThrew(import, "IllegalStateException: Insufficient permissions") },
            { assertAudit(import) },
            { assertEquals(0, newsByTitle("V4 import without show").size) },
        )
    }

    // ---------------------------------------------------------------- settings page

    @Test
    fun newsSettingsUpdate() {
        val original = newsComponent.allSettings
            .filterIsInstance<MutableSetting<*>>()
            .associate { it.property to it.getStringValue() }
        try {
            val superuserOutcome = perform(superuser, settingsForm("V4 superuser title"))
            val superuserTitle = newsComponent.title
            val limitedOutcome = perform(staffLimited, settingsForm("V4 limited title"))
            val limitedTitle = newsComponent.title
            val noneOutcome = perform(staffNone, settingsForm("V4 none title"))
            val noneTitle = newsComponent.title

            checkAll(
                { assertRedirect(superuserOutcome, SETTINGS) },
                { assertEquals("V4 superuser title", superuserTitle) },
                { assertAudit(superuserOutcome, "EDIT | news | ${actor(superuser)} | ${settingsValues("V4 superuser title")}") },
                { assertRedirect(limitedOutcome, SETTINGS) },
                { assertEquals("V4 limited title", limitedTitle) },
                { assertAudit(limitedOutcome, "EDIT | news | ${actor(staffLimited)} | ${settingsValues("V4 limited title")}") },
                { assertDenied(noneOutcome, "NEWS_CONTROL") },
                { assertEquals("V4 limited title", noneTitle, "unchanged by the denied request") },
                {
                    assertAudit(
                        noneOutcome,
                        "UNAUTH | news | ${actor(staffNone)} | Unauthorized request to POST news/settings, required permission: NEWS_CONTROL",
                    )
                },
            )
        } finally {
            newsComponent.allSettings
                .filterIsInstance<MutableSetting<*>>()
                .forEach { setting -> original[setting.property]?.let { setting.parseAndSet(it) } }
        }
    }

    // ---------------------------------------------------------------- CSV export and import

    @Test
    fun newsCsvExportAsSuperuser() {
        createNews("V4 export")
        val outcome = perform(superuser, get("$NEWS/export/csv"))
        val response = outcome.result!!.response
        val lines = response.contentAsString.lines()

        checkAll(
            { assertEquals(200, response.status) },
            { assertEquals("application/octet-stream", response.contentType) },
            { assertEquals("attachment; filename=\"news-export.csv\"", response.getHeader("Content-Disposition")) },
            { assertEquals(EXPORT_HEADER, lines.first()) },
            { assertTrue(lines.any { it.contains("V4 export") }, "exported row") },
            { assertAudit(outcome) },
        )
    }

    @Test
    fun newsCsvImportAsSuperuser() {
        val csv = EXPORT_HEADER + "\n" +
            "\"V4 import one brief\",\"V4 import one content\",false,GUEST,0,\"V4 import one\",v4-import-one,true\n" +
            "\"V4 import two brief\",\"V4 import two content\",true,STAFF,0,\"V4 import two\",v4-import-two,false\n"
        val countBefore = newsRepository.count()
        val outcome = perform(superuser, csvUpload(csv))

        val one = newsByTitle("V4 import one").singleOrNull()
        val two = newsByTitle("V4 import two").singleOrNull()
        checkAll(
            { assertView(outcome, "resource") },
            { assertEquals(2L, outcome.model("importedCount")) },
            { assertEquals(countBefore + 2, newsRepository.count()) },
            { assertEquals("v4-import-one", one?.url) },
            { assertEquals(true, one?.visible) },
            { assertEquals(RoleType.STAFF, two?.minRole) },
            { assertEquals(true, two?.highlighted) },
            { assertAudit(outcome, "CREATE | news | ${actor(superuser)} | imported news (new entities: 2)") },
        )
    }

    /** B5: the CSV endpoints throw instead of showing admin403, and write no audit row. */
    @Test
    fun newsCsvDeniedForStaffWithoutPermissions() {
        val countBefore = newsRepository.count()
        val export = perform(staffNone, get("$NEWS/export/csv"))
        val import = perform(staffNone, csvUpload(EXPORT_HEADER + "\n\"b\",\"c\",false,GUEST,0,\"V4 import denied\",v4-denied,true\n"))

        checkAll(
            { assertThrew(export, "IllegalStateException: Insufficient permissions") },
            { assertAudit(export) },
            { assertThrew(import, "IllegalStateException: Insufficient permissions") },
            { assertAudit(import) },
            { assertEquals(countBefore, newsRepository.count()) },
        )
    }

    // ---------------------------------------------------------------- TwoDeepEntityPage and DashboardPage

    @Test
    fun twoDeepEntityPage() {
        val allowed = perform(superuser, get("/admin/control/riddles-by-groups"))
        val denied = perform(staffNone, get("/admin/control/riddles-by-groups"))
        val deniedInner = perform(staffLimited, get("/admin/control/riddles-by-groups/view/1"))

        checkAll(
            { assertView(allowed, "overview4") },
            { assertEquals("Riddle csoportonként", allowed.model("title")) },
            { assertAudit(allowed) },
            { assertDenied(denied, "RIDDLE_SUBMISSIONS_SHOW") },
            {
                assertAudit(
                    denied,
                    "UNAUTH | riddle | ${actor(staffNone)} | Unauthorized request to GET /riddles-by-groups, required permission: RIDDLE_SUBMISSIONS_SHOW",
                )
            },
            { assertDenied(deniedInner, "RIDDLE_SUBMISSIONS_SHOW") },
            {
                assertAudit(
                    deniedInner,
                    "UNAUTH | riddle | ${actor(staffLimited)} | Unauthorized request to GET /riddles-by-groups/view/1, required permission: RIDDLE_SUBMISSIONS_SHOW",
                )
            },
        )
    }

    @Test
    fun dashboardPage() {
        val allowed = perform(superuser, get("/admin/control/instance-info"))
        val denied = perform(staffLimited, get("/admin/control/instance-info"))

        checkAll(
            { assertView(allowed, "dashboard") },
            { assertEquals("Szerver adatok", allowed.model("title")) },
            { assertAudit(allowed) },
            { assertDenied(denied, "SHOW_INSTANCE_INFO") },
            {
                assertAudit(
                    denied,
                    "UNAUTH | app | ${actor(staffLimited)} | Unauthorized request to GET /instance-info, required permission: SHOW_INSTANCE_INFO",
                )
            },
        )
    }

    // ---------------------------------------------------------------- A1: debt scanner endpoints

    @Test
    fun sellScannerChecksProductTypePermission() {
        val seller = persona("sell-food", RoleType.STAFF, listOf(StaffPermissions.PERMISSION_SELL_FOOD.permissionString))
        val food = productRepository.save(ProductEntity(name = "V4 food", price = 100, type = ProductType.FOOD, available = true))
        val merch = productRepository.save(ProductEntity(name = "V4 merch", price = 200, type = ProductType.MERCH, available = true))

        val foodPage = perform(seller, get("$SELL/${food.id}"))
        val merchPage = perform(seller, get("$SELL/${merch.id}"))
        val deniedPage = perform(staffNone, get("$SELL/${food.id}"))
        val resolved = perform(seller, json(post("$SELL/resolve"), """{"cmschId":"cmsch1"}"""))
        val deniedResolve = perform(staffNone, json(post("$SELL/resolve"), """{"cmschId":"cmsch1"}"""))
        val sold = perform(seller, json(post("$SELL/buy-neptun"), """{"productId":${food.id},"neptun":"hitman"}"""))
        val deniedSale = perform(seller, json(post("$SELL/buy-neptun"), """{"productId":${merch.id},"neptun":"hitman"}"""))
        val deniedCmschIdSale = perform(staffNone, json(post("$SELL/buy-cmschid"), """{"productId":${food.id},"cmschId":"cmsch1"}"""))

        checkAll(
            { assertView(foodPage, "scanner") },
            { assertAudit(foodPage) },
            { assertDenied(merchPage, "DEBT_SELL_MERCH") },
            {
                assertAudit(
                    merchPage,
                    "UNAUTH | debt | ${actor(seller)} | Unauthorized request to GET /sell/${merch.id}, required permission: DEBT_SELL_MERCH",
                )
            },
            { assertDenied(deniedPage, "DEBT_SELL_FOOD") },
            { assertEquals("Random Npc 1", resolved.result?.response?.contentAsString) },
            { assertAudit(resolved) },
            { assertEquals(403, deniedResolve.result?.response?.status) },
            {
                assertAudit(
                    deniedResolve,
                    "UNAUTH | debt | ${actor(staffNone)} | Unauthorized request to POST /sell/resolve, required permission: " +
                        "DEBT_SELL_ANY_PRODUCT or DEBT_SELL_FOOD or DEBT_SELL_MERCH",
                )
            },
            { assertEquals("\"SOLD\"", sold.result?.response?.contentAsString) },
            { assertAudit(sold, "CREATE | debt | ${actor(seller)} | sold product ${food.id} to neptun: HITMAN") },
            { assertEquals("\"INVALID_PERMISSIONS\"", deniedSale.result?.response?.contentAsString) },
            {
                assertAudit(
                    deniedSale,
                    "UNAUTH | debt | ${actor(seller)} | Unauthorized request to POST /sell/buy-neptun, required permission: DEBT_SELL_MERCH",
                )
            },
            { assertEquals("\"INVALID_PERMISSIONS\"", deniedCmschIdSale.result?.response?.contentAsString) },
            {
                assertAudit(
                    deniedCmschIdSale,
                    "UNAUTH | debt | ${actor(staffNone)} | Unauthorized request to POST /sell/buy-cmschid, required permission: DEBT_SELL_FOOD",
                )
            },
        )
    }

    // ---------------------------------------------------------------- A2: admission resolve endpoints

    @Test
    fun admissionResolveRequiresValidatePermission() {
        val denied = perform(staffNone, json(post("/admin/admission/resolve"), """{"cmschId":"cmsch1"}"""))
        val deniedForm = perform(staffLimited, json(post("/admin/admission/resolve/1"), """{"cmschId":"cmsch1"}"""))
        val deniedTicket = perform(staffNone, json(post("/admin/admission/ticket-resolve"), """{"cmschId":"cmsch1"}"""))

        checkAll(
            { assertThrew(denied, "IllegalStateException: Insufficient permissions") },
            {
                assertAudit(
                    denied,
                    "UNAUTH | admission | ${actor(staffNone)} | Unauthorized request to POST /admission/resolve, required permission: ADMISSION_VALIDATE",
                )
            },
            { assertThrew(deniedForm, "IllegalStateException: Insufficient permissions") },
            {
                assertAudit(
                    deniedForm,
                    "UNAUTH | admission | ${actor(staffLimited)} | Unauthorized request to POST /admission/resolve/1, required permission: ADMISSION_VALIDATE",
                )
            },
            { assertThrew(deniedTicket, "IllegalStateException: Insufficient permissions") },
            {
                assertAudit(
                    deniedTicket,
                    "UNAUTH | admission | ${actor(staffNone)} | Unauthorized request to POST /admission/ticket-resolve, required permission: ADMISSION_VALIDATE",
                )
            },
        )
    }

    // ---------------------------------------------------------------- A7: permission group add/remove

    @Test
    fun permissionGroupAddAndRemove() {
        val assign = "/admin/control/permission-groups-assign"
        val forUsers = "/admin/control/permission-groups-for-users"
        val group = permissionGroupRepository.save(PermissionGroupEntity(key = "V4_PG", displayName = "V4 group"))
        val target = persona("pg-target", RoleType.STAFF)

        val deniedAdd = perform(staffNone, post("$assign/1/add/1"))
        val deniedRemove = perform(staffNone, post("$forUsers/1/remove/1"))
        val badAdd = perform(superuser, post("$assign/999999/add/999999"))
        val badRemove = perform(superuser, post("$forUsers/999999/remove/999999"))
        val getAdd = perform(superuser, get("$assign/${group.id}/add/${target.id}"))
        val assignPage = perform(superuser, get("$assign/${group.id}"))
        val added = perform(superuser, post("$assign/${group.id}/add/${target.id}"))
        val groupsAfterAdd = userRepository.findById(target.id).orElseThrow().permissionGroups
        val usersPage = perform(superuser, get("$forUsers/${group.id}"))
        val removed = perform(superuser, post("$forUsers/${group.id}/remove/${target.id}"))
        val groupsAfterRemove = userRepository.findById(target.id).orElseThrow().permissionGroups
        val newsPage = perform(superuser, get(NEWS))

        fun html(outcome: Outcome) = outcome.result?.response?.contentAsString ?: ""

        checkAll(
            { assertDenied(deniedAdd, "USER_EDIT") },
            {
                assertAudit(
                    deniedAdd,
                    "UNAUTH | userHandling | ${actor(staffNone)} | Unauthorized request to POST /permission-groups-assign/1/add/1, required permission: USER_EDIT",
                )
            },
            { assertDenied(deniedRemove, "USER_EDIT") },
            {
                assertAudit(
                    deniedRemove,
                    "UNAUTH | userHandling | ${actor(staffNone)} | Unauthorized request to POST /permission-groups-for-users/1/remove/1, required permission: USER_EDIT",
                )
            },
            { assertView(badAdd, "admin404") },
            { assertAudit(badAdd) },
            { assertView(badRemove, "admin404") },
            { assertAudit(badRemove) },
            // A7: GET no longer changes anything
            { assertEquals(405, getAdd.result?.response?.status, "GET add status") },
            { assertAudit(getAdd) },
            { assertView(assignPage, "overview4") },
            { assertTrue(html(assignPage).contains("class=\"control-action-form\""), "POST form for the add action") },
            { assertTrue(html(assignPage).contains("\"post\":true"), "add action marked as POST") },
            { assertRedirect(added, "$assign/${group.id}") },
            {
                assertAudit(
                    added,
                    "EDIT | userHandling | ${actor(superuser)} | Added permission group: V4_PG to user ${target.userName}",
                )
            },
            { assertTrue(groupsAfterAdd.split(",").contains("V4_PG"), "group added: $groupsAfterAdd") },
            { assertView(usersPage, "overview4") },
            { assertTrue(html(usersPage).contains("class=\"control-action-form\""), "POST form for the remove action") },
            { assertRedirect(removed, "$forUsers/${group.id}") },
            {
                assertAudit(
                    removed,
                    "EDIT | userHandling | ${actor(superuser)} | Removed permission group: V4_PG for user ${target.userName}",
                )
            },
            { assertFalse(groupsAfterRemove.split(",").contains("V4_PG"), "group removed: $groupsAfterRemove") },
            // Pages without POST actions keep their old script: no CSRF constants, no "post" key
            { assertFalse(html(newsPage).contains("csrfToken"), "CSRF constants on a page without POST actions") },
            { assertFalse(html(newsPage).contains("\"post\""), "post key on a page without POST actions") },
        )
    }

    @Test
    fun permissionGroupViewPagesMissingIdIsNotFound() {
        val assignPage = perform(superuser, get("/admin/control/permission-groups-assign/999999"))
        val usersPage = perform(superuser, get("/admin/control/permission-groups-for-users/999999"))

        checkAll(
            { assertView(assignPage, "admin404") },
            { assertAudit(assignPage) },
            { assertView(usersPage, "admin404") },
            { assertAudit(usersPage) },
        )
    }

    // ---------------------------------------------------------------- A4: form sheets refresh

    @Test
    fun formSheetsRefreshRequiresCreateSheets() {
        val denied = perform(staffLimited, get("/admin/control/forms/refresh/1"))

        checkAll(
            { assertDenied(denied, "SHEETS_CREATE") },
            {
                assertAudit(
                    denied,
                    "UNAUTH | form | ${actor(staffLimited)} | Unauthorized request to GET /forms/refresh/1, required permission: SHEETS_CREATE",
                )
            },
        )
    }

    // ---------------------------------------------------------------- A5: debts of my group

    @Test
    fun debtsOfMyGroupOnlyAllowsOwnGroup() {
        val groups = groupRepository.findAll().sortedBy { it.id }
        val ownGroup = groups[0].id
        val otherGroup = groups[1].id
        // The database puts the member in ownGroup; the session principal still carries otherGroup from an earlier
        // login, so the check must use the stored group (A5)
        val stored = persona("debt-group", RoleType.STAFF)
        userRepository.save(userRepository.findById(stored.id).orElseThrow().also { it.group = groups[0] })
        val member = stored.copy(groupId = otherGroup, groupName = groups[1].name)
        val own = soldProductRepository.save(
            SoldProductEntity(product = "V4 own", price = 10, ownerId = 1, ownerName = "owner", responsibleGroupId = ownGroup)
        )
        val other = soldProductRepository.save(
            SoldProductEntity(product = "V4 other", price = 20, ownerId = 1, ownerName = "owner", responsibleGroupId = otherGroup)
        )

        val ownPage = perform(member, get("$DEBTS/payed/${own.id}"))
        val otherPage = perform(member, get("$DEBTS/payed/${other.id}"))
        val missingPage = perform(member, get("$DEBTS/payed/999999"))
        val otherPayed = perform(member, post("$DEBTS/payed/${other.id}"))
        val ownPayed = perform(member, post("$DEBTS/payed/${own.id}"))

        checkAll(
            { assertView(ownPage, "payed") },
            { assertAudit(ownPage) },
            { assertDenied(otherPage, "HAS_GROUP") },
            {
                assertAudit(
                    otherPage,
                    "UNAUTH | debt | ${actor(member)} | Unauthorized request to GET /debts-of-my-group/payed/${other.id} (debt of another group), required permission: HAS_GROUP",
                )
            },
            { assertView(missingPage, "admin404") },
            { assertAudit(missingPage) },
            { assertDenied(otherPayed, "HAS_GROUP") },
            {
                assertAudit(
                    otherPayed,
                    "UNAUTH | debt | ${actor(member)} | Unauthorized request to POST /debts-of-my-group/payed/${other.id} (debt of another group), required permission: HAS_GROUP",
                )
            },
            { assertFalse(soldProductRepository.findById(other.id).orElseThrow().payed, "other group's debt paid") },
            { assertRedirect(ownPayed, DEBTS) },
            {
                assertAudit(
                    ownPayed,
                    "EDIT | debt | ${actor(member)} | debt ${own.id} marked as paid ('V4 own'(10 JMF) of 'owner'(1))",
                )
            },
            { assertTrue(soldProductRepository.findById(own.id).orElseThrow().payed, "own group's debt paid") },
        )
    }

    // ---------------------------------------------------------------- A6: submitted tasks filtered export

    @Test
    fun submittedTasksFilteredExportRequiresControlTasks() {
        val taskController = persona("task-control", RoleType.STAFF, listOf(ControlPermissions.PERMISSION_CONTROL_TASKS.permissionString))
        val groupEditor = persona("group-edit", RoleType.STAFF, listOf(StaffPermissions.PERMISSION_EDIT_GROUPS.permissionString))

        val allowed = perform(taskController, get("/admin/control/submitted-tasks/filtered-export/csv"))
        val denied = perform(groupEditor, get("/admin/control/submitted-tasks/filtered-export/csv"))

        checkAll(
            { assertNull(allowed.error, "exception") },
            { assertEquals(200, allowed.result?.response?.status, "status") },
            {
                assertEquals(
                    "attachment; filename=\"submitted-tasks-filtered-export.csv\"",
                    allowed.result?.response?.getHeader("Content-Disposition"),
                )
            },
            { assertAudit(allowed) },
            { assertThrew(denied, "IllegalStateException: Insufficient permissions") },
            {
                assertAudit(
                    denied,
                    "UNAUTH | task | ${actor(groupEditor)} | Unauthorized request to GET /submitted-tasks/filtered-export/csv, required permission: TASK_CONTROL",
                )
            },
        )
    }

    // ---------------------------------------------------------------- custom details render (R14)

    @Test
    fun rateTasksGradeMissingIdFailsToRender() {
        val page = perform(superuser, get("/admin/control/rate-tasks/grade/999999"))

        checkAll(
            // The details template cannot render without data: a bad id gives a 500 instead of admin404
            { assertThrew(page, "NullPointerException: Cannot invoke \"Object.getClass()\" because \"obj\" is null") },
            { assertAudit(page) },
        )
    }

    // ---------------------------------------------------------------- riddle microservice dashboard actions

    @Test
    fun riddleMicroserviceActions() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/remote-api/riddle/") { exchange ->
            val body = "${exchange.requestURI.path.substringAfterLast('/')}&ok".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val previousUrl = riddleComponent.microserviceNodeBaseUrl
        try {
            riddleComponent.microserviceNodeBaseUrl = "http://127.0.0.1:${server.address.port}"
            val actions = listOf(
                "reload-riddle-and-category-cache" to 3,
                "reload-all" to 4,
                "save-all" to 5,
                "force-unlock-everything" to 6,
                "ping" to 7,
            )
            val checks = actions.flatMap { (action, card) ->
                val allowed = perform(superuser, post("$RIDDLE_MS/$action"))
                val denied = perform(staffLimited, post("$RIDDLE_MS/$action"))
                listOf(
                    { assertRedirect(allowed, "$RIDDLE_MS?card=$card&message=$action%26ok#$card") },
                    {
                        assertAudit(
                            allowed,
                            "FINE | riddle | ${actor(superuser)} | Remote command sent to:$action response:$action&ok",
                        )
                    },
                    { assertThrew(denied, "IllegalStateException: Insufficient permissions") },
                    { assertAudit(denied) },
                )
            }
            checkAll(*checks.toTypedArray())
        } finally {
            riddleComponent.microserviceNodeBaseUrl = previousUrl
            server.stop(0)
        }
    }

    // ---------------------------------------------------------------- push notification dashboards

    @Test
    fun pushNotificationSends() {
        val group = groupRepository.findAll().minBy { it.id }
        val toGroup = perform(
            superuser,
            post("$PUSH-group/send-to-group").param("groupId", "${group.id}: x").param("title", "T&1").param("body", "B")
                .param("image", "").param("url", "u")
        )
        val toRole = perform(
            superuser,
            post("$PUSH-role/send-to-role").param("role", "${RoleType.STAFF.value}: STAFF").param("title", "T")
                .param("body", "B#2").param("image", "i").param("url", "")
        )
        val toUser = perform(
            superuser,
            post("$PUSH-user/send-to-user").param("userId", "1: x").param("title", "T").param("body", "B")
                .param("image", "i").param("url", "u")
        )
        val toAll = perform(
            superuser,
            post("$PUSH-user/send-to-all-users").param("allTitle", "AT").param("allBody", "AB")
                .param("allImage", "").param("allUrl", "au")
        )
        val denied = perform(staffLimited, post("$PUSH-group/send-to-group").param("groupId", "1").param("title", "T").param("body", "B"))

        checkAll(
            {
                assertRedirectIgnoringCsrf(
                    toGroup,
                    "$PUSH-group?" +
                        "image=&groupId=${group.id}%3A+x&title=T%261&body=B&message=%C3%89rtes%C3%ADt%C3%A9s+elk%C3%BCldve+0+eszk%C3%B6zre&url=u&card=2#2",
                )
            },
            {
                assertAudit(
                    toGroup,
                    "FINE | pushnotification | ${actor(superuser)} | sent a push notification to group: ${group.id} title: T&1, body: B, image:  url: u",
                )
            },
            {
                assertRedirectIgnoringCsrf(
                    toRole,
                    "$PUSH-role?" +
                        "image=i&role=${RoleType.STAFF.value}%3A+STAFF&title=T&body=B%232&message=%C3%89rtes%C3%ADt%C3%A9s+elk%C3%BCldve+0+eszk%C3%B6zre&url=&card=2#2",
                )
            },
            {
                assertAudit(
                    toRole,
                    "FINE | pushnotification | ${actor(superuser)} | sent a push notification to role: ${RoleType.STAFF.displayName} title: T, body: B#2, image: i url: ",
                )
            },
            {
                assertRedirectIgnoringCsrf(
                    toUser,
                    "$PUSH-user?" +
                        "image=i&title=T&body=B&message=%C3%89rtes%C3%ADt%C3%A9s+elk%C3%BCldve+0+eszk%C3%B6zre&userId=1%3A+x&url=u&card=2#2",
                )
            },
            {
                assertAudit(
                    toUser,
                    "FINE | pushnotification | ${actor(superuser)} | sent a push notification to user: title: T, body: B, image: i url:u to user: 1",
                )
            },
            {
                assertRedirectIgnoringCsrf(
                    toAll,
                    "$PUSH-user?" +
                        "allUrl=au&allTitle=AT&allBody=AB&allImage=&message=%C3%89rtes%C3%ADt%C3%A9s+elk%C3%BCldve+0+eszk%C3%B6zre&card=3#3",
                )
            },
            {
                assertAudit(
                    toAll,
                    "FINE | pushnotification | ${actor(superuser)} | sent a push notification to all users: title: AT, body: AB, image:  url:au",
                )
            },
            { assertThrew(denied, "IllegalStateException: Insufficient permissions") },
            { assertAudit(denied) },
        )
    }

    // ---------------------------------------------------------------- leaderboard toplists (R19)

    @Test
    fun leaderboardRefreshAndCsv() {
        val checks = listOf("user-toplist", "group-toplist").flatMap { view ->
            val refreshed = perform(superuser, get("$TOPLIST/$view/refresh"))
            val refreshDenied = perform(staffLimited, get("$TOPLIST/$view/refresh"))
            val csv = perform(superuser, get("$TOPLIST/$view/save/csv"))
            val csvDenied = perform(staffLimited, get("$TOPLIST/$view/save/csv"))
            listOf(
                { assertRedirect(refreshed, "$TOPLIST/$view") },
                { assertAudit(refreshed) },
                { assertDenied(refreshDenied, "LEADERBOARD_CONTROL") },
                {
                    assertAudit(
                        refreshDenied,
                        "UNAUTH | leaderboard | ${actor(staffLimited)} | Unauthorized request to GET /$view/refresh, required permission: LEADERBOARD_CONTROL",
                    )
                },
                { assertNull(csv.error, "exception") },
                { assertEquals(200, csv.result?.response?.status, "status") },
                {
                    assertEquals(
                        "attachment; filename=\"$view-export.csv\"",
                        csv.result?.response?.getHeader("Content-Disposition"),
                    )
                },
                { assertAudit(csv) },
                { assertThrew(csvDenied, "IllegalStateException: Insufficient permissions") },
                { assertAudit(csvDenied) },
            )
        }
        checkAll(*checks.toTypedArray())
    }

    // ---------------------------------------------------------------- support thread actions (R27)

    @Test
    fun supportThreadActions() {
        val id = supportThreadRepository.save(
            SupportThreadEntity(uuid = "v4-support-thread", title = "V4 support", uuidSecret = "v4-secret")
        ).id
        val view = "$SUPPORT/view/$id"

        val claimed = perform(superuser, post("$SUPPORT/claim/$id"))
        val solverAfterClaim = supportThreadRepository.findById(id).orElseThrow().solver
        val commented = perform(superuser, post("$SUPPORT/reply/$id").param("content", "V4 comment").param("internalOnly", "true"))
        val replied = perform(superuser, post("$SUPPORT/reply/$id").param("content", "V4 reply").param("solver", "V4 solver"))
        val afterReply = supportThreadRepository.findById(id).orElseThrow()
        val blankReply = perform(superuser, post("$SUPPORT/reply/$id").param("content", " "))
        val closed = perform(superuser, post("$SUPPORT/close/$id"))
        val statusAfterClose = supportThreadRepository.findById(id).orElseThrow().status
        val reopened = perform(superuser, post("$SUPPORT/reopen/$id"))
        val statusAfterReopen = supportThreadRepository.findById(id).orElseThrow().status
        val denied = listOf("claim", "close", "reopen").map { it to perform(staffNone, post("$SUPPORT/$it/$id")) } +
            ("reply" to perform(staffNone, post("$SUPPORT/reply/$id").param("content", "V4 denied")))

        checkAll(
            { assertRedirect(claimed, view) },
            { assertAudit(claimed, "EDIT | support | ${actor(superuser)} | Admin claimed support thread $id") },
            { assertEquals(superuser.userName, solverAfterClaim, "solver after claim") },
            { assertRedirect(commented, view) },
            { assertAudit(commented, "EDIT | support | ${actor(superuser)} | Admin internal comment on support thread $id") },
            { assertRedirect(replied, view) },
            { assertAudit(replied, "EDIT | support | ${actor(superuser)} | Admin reply on support thread $id") },
            { assertEquals("V4 solver", afterReply.solver, "solver after reply") },
            { assertEquals(SupportThreadStatus.WAITING_FOR_CUSTOMER, afterReply.status, "status after reply") },
            { assertRedirect(blankReply, view) },
            { assertAudit(blankReply) },
            { assertRedirect(closed, view) },
            { assertAudit(closed, "EDIT | support | ${actor(superuser)} | Admin closed support thread $id") },
            { assertEquals(SupportThreadStatus.DONE, statusAfterClose, "status after close") },
            { assertRedirect(reopened, view) },
            { assertAudit(reopened, "EDIT | support | ${actor(superuser)} | Admin reopened support thread $id") },
            { assertEquals(SupportThreadStatus.WAITING_FOR_ADMIN, statusAfterReopen, "status after reopen") },
            *denied.flatMap { (action, outcome) ->
                listOf(
                    { assertRedirect(outcome, SUPPORT) },
                    {
                        assertAudit(
                            outcome,
                            "UNAUTH | support | ${actor(staffNone)} | Unauthorized request to POST /support/$action/$id, required permission: SUPPORT_ANSWER",
                        )
                    },
                )
            }.toTypedArray(),
        )
    }

    // ---------------------------------------------------------------- C20: form responses CSV dates

    @Test
    fun formResponsesCsvShowsTheCreationYear() {
        val csv = perform(superuser, get("/admin/control/signup-responses/export/csv/1"))
        val body = csv.result?.response?.contentAsString ?: ""
        val year = java.time.Year.now().value.toString()

        checkAll(
            { assertNull(csv.error, "exception") },
            { assertEquals(200, csv.result?.response?.status, "status") },
            { assertFalse(body.contains(" 1970"), "creation date in 1970: $body") },
            { assertTrue(body.lines().getOrNull(1)?.contains(year) == true, "creation year $year: $body") },
        )
    }

    // ---------------------------------------------------------------- C25: master fill creation date

    @Test
    fun formMasterFillStoresSecondsAndLegacyMillisecondsExport() {
        val before = System.currentTimeMillis() / 1000
        val fill = perform(
            superuser,
            post("/admin/control/form-master-fill/form/1/send")
                .param("__ownerId", "424242")
                .param("__ownerName", "V4 master fill")
                .param("__ownerEmail", "")
        )
        val after = System.currentTimeMillis() / 1000
        val stored = responseRepository.findTop1ByFormIdOrderByLineDesc(1).first()
        responseRepository.save(
            ResponseEntity(formId = 1, submitterUserName = "V4 legacy ms", creationDate = System.currentTimeMillis(), submission = "{}")
        )
        val csv = perform(superuser, get("/admin/control/signup-responses/export/csv/1"))
        val legacyLine = csv.result?.response?.contentAsString?.lines()?.firstOrNull { it.contains("V4 legacy ms") } ?: ""
        val year = java.time.Year.now().value.toString()

        checkAll(
            { assertNull(fill.error, "exception") },
            { assertTrue(fill.result?.response?.redirectedUrl?.startsWith("/admin/control/form-master-fill/form/1?card=2&") == true, "redirect") },
            { assertEquals("V4 master fill", stored.submitterUserName, "stored response") },
            { assertTrue(stored.creationDate in before..after, "creation date in seconds: ${stored.creationDate}") },
            { assertTrue(legacyLine.contains(year), "legacy millisecond row exported with year $year: $legacyLine") },
        )
    }

    // ---------------------------------------------------------------- sheets wizard redirect

    @Test
    fun sheetsWizardEncodesTheTokenInTheRedirect() {
        // Not a script.google.com URL, so the wizard answers CONNECTION_ERROR without any network call
        val outcome = perform(
            superuser,
            post("/admin/control/sheets-setup-wizard/form/1")
                .param("token", "a&b=c #d")
                .param("url", "https://example.invalid/")
                .param("name", "V4 sheets")
        )

        checkAll(
            { assertNull(outcome.error, "exception") },
            { assertEquals(302, outcome.result?.response?.status, "status") },
            {
                val redirect = outcome.result?.response?.redirectedUrl ?: ""
                assertTrue(redirect.contains("&token=a%26b%3Dc+%23d&name=V4+sheets#3"), "redirect: $redirect")
            },
            { assertAudit(outcome) },
        )
    }

    // ---------------------------------------------------------------- helpers

    /** What one request did: the MVC result (or the exception it threw) and the audit rows it wrote. */
    class Outcome(val result: MvcResult?, val error: Throwable?, val audit: List<String>, val leakedTransaction: Boolean) {
        fun model(key: String): Any? = result?.modelAndView?.model?.get(key)
    }

    /** Performs the request as [persona] and collects the audit rows written meanwhile as `level | component | actor | content`. */
    fun perform(persona: CmschUserPrincipal, request: AbstractMockHttpServletRequestBuilder<*>): Outcome {
        val auditBefore = lastAuditId()
        var result: MvcResult? = null
        var error: Throwable? = null
        try {
            result = mvc.perform(request.with(asUser(persona)).with(csrf())).andReturn()
        } catch (e: Throwable) {
            error = generateSequence(e) { it.cause?.takeIf { cause -> cause !== it } }.last()
        }
        val leaked = TransactionLeaks.cleanUp()
        val audit = auditSince(auditBefore).map {
            "${it.level} | ${it.component} | ${it.actor} | ${Normalizer.normalize(it.content)}"
        }
        return Outcome(result, error, audit, leaked)
    }

    fun json(request: AbstractMockHttpServletRequestBuilder<*>, body: String): AbstractMockHttpServletRequestBuilder<*> =
        request.contentType(MediaType.APPLICATION_JSON).content(body)

    fun actor(persona: CmschUserPrincipal) = "${persona.internalId}@${persona.userName}"

    fun createNews(title: String): NewsEntity =
        newsRepository.save(NewsEntity(title = title, url = title.lowercase().replace(' ', '-'), content = "content"))

    fun newsByTitle(title: String) = newsRepository.findAll().filter { it.title == title }

    /** The fields the details form posts for a news entity (see the GenerateInput annotations of [NewsEntity]). */
    fun newsForm(request: AbstractMockHttpServletRequestBuilder<*>, title: String, url: String): AbstractMockHttpServletRequestBuilder<*> =
        request
            .param("title", title)
            .param("url", url)
            .param("briefContent", "brief")
            .param("content", "content")
            .param("imageUrl", "")
            .param("visible", "on")
            .param("timestamp", "0")
            .param("minRole", "STAFF")
            .param("ogTitle", "og title")
            .param("ogImage", "")
            .param("ogDescription", "og description")

    /** The audit content of a create/edit posted by [newsForm]. */
    fun newValues(title: String, url: String) =
        "entity new value: title=$title, url=$url, briefContent=brief, content=content, imageUrl=, visible=true, " +
            "highlighted=false, timestamp=0, minRole=STAFF, ogTitle=og title, ogImage=, ogDescription=og description, "

    fun settingsForm(title: String): AbstractMockHttpServletRequestBuilder<*> =
        multipart(SETTINGS)
            .param("title", title)
            .param("menuDisplayName", "Hírek")
            .param("showDetails", "on")

    /** The audit content of a settings update posted by [settingsForm]. */
    fun settingsValues(title: String) =
        "component-edit new value: title=$title, menuDisplayName=Hírek, showDetails=true, "

    fun csvUpload(csv: String): AbstractMockHttpServletRequestBuilder<*> =
        multipart("$NEWS/import/csv").file(MockMultipartFile("file", "news.csv", "text/csv", csv.toByteArray()))

    fun assertView(outcome: Outcome, view: String) {
        assertNull(outcome.error, "exception")
        assertEquals(200, outcome.result!!.response.status, "status")
        assertEquals(view, outcome.result.modelAndView?.viewName, "view")
        assertFalse(outcome.leakedTransaction, "leaked transaction")
    }

    fun assertDenied(outcome: Outcome, permission: String) {
        assertView(outcome, "admin403")
        assertEquals(permission, outcome.model("permission"), "permission")
    }

    fun assertRedirect(outcome: Outcome, url: String) {
        assertNull(outcome.error, "exception")
        assertEquals(302, outcome.result!!.response.status, "status")
        assertEquals(url, outcome.result.response.redirectedUrl, "redirect")
        assertFalse(outcome.leakedTransaction, "leaked transaction")
    }

    /** Like [assertRedirect], with the volatile `_csrf` parameter that MockMvc posts removed from the URL. */
    fun assertRedirectIgnoringCsrf(outcome: Outcome, url: String) {
        assertNull(outcome.error, "exception")
        assertEquals(302, outcome.result!!.response.status, "status")
        assertEquals(url, outcome.result.response.redirectedUrl?.replace(Regex("_csrf=[^&#]*&?"), ""), "redirect")
        assertFalse(outcome.leakedTransaction, "leaked transaction")
    }

    fun assertThrew(outcome: Outcome, error: String) {
        assertEquals(error, outcome.error?.let { "${it.javaClass.simpleName}: ${it.message}" })
        assertFalse(outcome.leakedTransaction, "leaked transaction")
    }

    fun assertAudit(outcome: Outcome, vararg rows: String) = assertEquals(rows.toList(), outcome.audit, "audit rows")

    private fun checkAll(vararg checks: () -> Unit) = assertAll(*checks.map { Executable { it() } }.toTypedArray())

    companion object {
        const val NEWS = "/admin/control/news"
        const val SELL = "/admin/sell"
        const val DEBTS = "/admin/control/debts-of-my-group"
        const val RIDDLE_MS = "/admin/control/riddle-ms"
        const val PUSH = "/admin/control/pushnotification-to"
        const val TOPLIST = "/admin/control"
        const val SETTINGS = "/admin/control/component/news/settings"
        const val SUPPORT = "/admin/control/support"
        const val EXPORT_HEADER = "briefContent,content,highlighted,minRole,timestamp,title,url,visible"
    }
}
