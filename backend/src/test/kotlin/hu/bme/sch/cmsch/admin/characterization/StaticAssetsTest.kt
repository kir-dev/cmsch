package hu.bme.sch.cmsch.admin.characterization

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get

/**
 * Every script and stylesheet the admin templates load from `static/` is served to anonymous users (the login page and
 * the standalone pages need them), and every file a vendored stylesheet points to with `url(...)` (fonts) exists.
 * Stage 7 of the admin dedup moved the third-party libraries from CDNs to `static/vendor/`.
 */
class StaticAssetsTest : AdminTestSupport() {

    private val resolver = PathMatchingResourcePatternResolver()

    private fun templateAssetPaths(): Set<String> {
        val attribute = Regex("""(?:th:)?(?:src|href)="(?:@\{)?(/[^"{}?#]+)\}?"""")
        return resolver.getResources("classpath:templates/**/*.html")
            .flatMap { resource -> attribute.findAll(resource.inputStream.reader().readText()).map { it.groupValues[1] } }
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

    private fun assertServed(paths: Set<String>) {
        val failures = paths.mapNotNull { path ->
            val response = mvc.perform(get(path)).andReturn().response
            if (response.status == 200 && response.contentAsByteArray.isNotEmpty()) null
            else "$path -> ${response.status} (${response.contentAsByteArray.size} bytes)"
        }
        assertEquals(listOf<String>(), failures)
    }
}
