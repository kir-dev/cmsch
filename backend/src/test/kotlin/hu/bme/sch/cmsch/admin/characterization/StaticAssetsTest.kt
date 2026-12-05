package hu.bme.sch.cmsch.admin.characterization

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get

/**
 * Every script and stylesheet the admin templates load from `static/` is served to anonymous users (the login page and
 * the standalone pages need them), including the ES modules they `import`, and every file a vendored stylesheet points
 * to with `url(...)` (fonts) or a vendored module loads with `import("./...")` (the qr-scanner worker) exists.
 * Stage 7 of the admin dedup moved the third-party libraries from CDNs to `static/vendor/`.
 */
class StaticAssetsTest : AdminTestSupport() {

    private val resolver = PathMatchingResourcePatternResolver()

    private fun templateAssetPaths(): Set<String> {
        val attribute = Regex("""(?:th:)?(?:src|href)="(?:@\{)?(/[^"{}?#]+)\}?"""")
        val moduleImport = Regex("""import\s+\w+\s+from\s+"(/[^"]+)"""")
        return resolver.getResources("classpath:templates/**/*.html")
            .flatMap { resource ->
                val html = resource.inputStream.reader().readText()
                (attribute.findAll(html) + moduleImport.findAll(html)).map { it.groupValues[1] }
            }
            .filter { !it.startsWith("//") && (it.endsWith(".js") || it.endsWith(".css") || it.startsWith("/vendor/")) }
            .toSortedSet()
    }

    private fun vendoredCssReferences(): Set<String> {
        val url = Regex("""url\(\s*['"]?([^'")]+)['"]?\s*\)""")
        return resolver.getResources("classpath:static/vendor/**/*.css").flatMap { resource ->
            val cssPath = resource.url.toString().substringAfter("/static")
            val base = cssPath.substringBeforeLast('/')
            url.findAll(resource.inputStream.reader().readText())
                .map { it.groupValues[1] }
                .filter { !it.startsWith("data:") }
                .map { if (it.startsWith("/")) it else normalize("$base/$it") }
        }.toSortedSet()
    }

    private fun vendoredJsImports(): Set<String> {
        val dynamicImport = Regex("""import\(\s*["'](\.{1,2}/[^"']+)["']\s*\)""")
        return resolver.getResources("classpath:static/vendor/**/*.js").flatMap { resource ->
            val base = resource.url.toString().substringAfter("/static").substringBeforeLast('/')
            dynamicImport.findAll(resource.inputStream.reader().readText()).map { normalize("$base/${it.groupValues[1]}") }
        }.toSortedSet()
    }

    private fun normalize(path: String): String {
        val parts = ArrayDeque<String>()
        path.split('/').forEach {
            when (it) {
                "", "." -> {}
                ".." -> parts.removeLast()
                else -> parts.addLast(it)
            }
        }
        return parts.joinToString("/", prefix = "/")
    }

    @Test
    fun templateAssetsAreServedAnonymously() {
        val paths = templateAssetPaths()
        assertTrue(paths.any { it.startsWith("/vendor/") }, "no vendored asset found in the templates: $paths")
        assertServed(paths)
    }

    @Test
    fun vendoredCssReferencesAreServedAnonymously() {
        assertServed(vendoredCssReferences())
    }

    @Test
    fun vendoredModuleImportsAreServedAnonymously() {
        val paths = vendoredJsImports()
        assertTrue(paths.isNotEmpty(), "no relative import() found in the vendored scripts")
        assertServed(paths)
    }

    private fun assertServed(paths: Set<String>) {
        val failures = paths.mapNotNull { path ->
            val response = mvc.perform(get(path)).andReturn().response
            if (response.status == 200 && response.contentAsByteArray.isNotEmpty()) null
            else "$path -> ${response.status} (${response.contentAsByteArray.size} bytes)"
        }
        assertEquals(listOf<String>(), failures)
    }
}
