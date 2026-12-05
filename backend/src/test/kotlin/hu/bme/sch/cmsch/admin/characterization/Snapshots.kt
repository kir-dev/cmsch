package hu.bme.sch.cmsch.admin.characterization

import org.junit.jupiter.api.Assertions.fail
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/**
 * Text snapshots for the characterization tests.
 *
 * Expected files live in `src/test/resources/characterization/`. A missing file is recorded and the test passes
 * (first run). To re-record after an intended change run the tests with the environment variable
 * `SNAPSHOTS_UPDATE=true` and explain the diff in the commit message.
 * On a mismatch the actual output is written to `build/characterization/actual/` so it can be diffed.
 */
object Snapshots {

    private val expectedRoot: Path = Path.of("src/test/resources/characterization")
    private val actualRoot: Path = Path.of("build/characterization/actual")
    private val update = System.getenv("SNAPSHOTS_UPDATE") == "true"

    fun assertMatches(name: String, actual: String) {
        val expectedFile = expectedRoot.resolve(name)
        if (update || !Files.exists(expectedFile)) {
            Files.createDirectories(expectedFile.parent)
            Files.writeString(expectedFile, actual)
            println("Snapshot recorded: $expectedFile")
            return
        }
        val expected = Files.readString(expectedFile).replace("\r\n", "\n")
        if (expected == actual) return

        val actualFile = actualRoot.resolve(name)
        Files.createDirectories(actualFile.parent)
        Files.writeString(actualFile, actual)
        val expectedLines = expected.lines()
        val actualLines = actual.lines()
        val firstDiff = (0 until maxOf(expectedLines.size, actualLines.size))
            .first { expectedLines.getOrNull(it) != actualLines.getOrNull(it) }
        fail<Unit>(
            "Snapshot $name differs (first difference at line ${firstDiff + 1}).\n" +
                "expected: ${expectedLines.getOrNull(firstDiff)}\n" +
                "actual:   ${actualLines.getOrNull(firstDiff)}\n" +
                "Compare $expectedFile with $actualFile"
        )
    }

    /** Writes a file under build/characterization/ for manual diffing (never compared). */
    fun writeArtifact(name: String, content: String) {
        val file = Path.of("build/characterization").resolve(name)
        Files.createDirectories(file.parent)
        Files.writeString(file, content)
    }

    fun shortHash(content: String): String =
        MessageDigest.getInstance("SHA-256").digest(content.toByteArray())
            .take(6).joinToString("") { "%02x".format(it) }
}

/** Removes the parts of rendered output that change between runs. */
object Normalizer {

    private val replacements = listOf(
        // CSRF tokens (hidden inputs and meta tags)
        Regex("""(name="_csrf"[^>]*?value=")[^"]*""") to "$1<csrf>",
        Regex("""(value=")[^"]*("[^>]*?name="_csrf")""") to "$1<csrf>$2",
        Regex("""(name="_csrf"[^>]*?content=")[^"]*""") to "$1<csrf>",
        Regex("""(content=")[^"]*("[^>]*?name="_csrf")""") to "$1<csrf>$2",
        // CSRF tokens inlined into scripts
        Regex("""(?i)(csrf\w*\s*[=:]\s*["'])[^"']*""") to "$1<csrf>",
        // MockHttpSession ids come from a JVM-wide counter, so they depend on which tests ran before
        Regex("""\bsession=\d+""") to "session=<n>",
        // memory figures on the instance info page
        Regex("""\d+ MB""") to "<n> MB",
        // UUIDs (internal ids of seeded users are random v7 UUIDs)
        Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""") to "<uuid>",
        // epoch millis / seconds (seed data is relative to "now")
        Regex("""(?<!\d|\d\.)1[6-9]\d{11}(?!\d|\.\d)""") to "<epoch-ms>",
        Regex("""(?<!\d|\d\.)1[6-9]\d{8}(?!\d|\.\d)""") to "<epoch>",
        // formatted dates and times
        Regex("""\d{4}-\d{2}-\d{2}[ T]\d{2}:\d{2}(:\d{2}(\.\d+)?)?(Z|[+-]\d{2}:?\d{2})?""") to "<datetime>",
        Regex("""\d{4}\.\s?\d{2}\.\s?\d{2}\.?(\s\d{2}:\d{2}(:\d{2})?)?""") to "<datetime>",
        // java.util.Date.toString() (e.g. the creation date column of the form responses CSV export)
        Regex("""\b(Mon|Tue|Wed|Thu|Fri|Sat|Sun) (Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec) \d{2} \d{2}:\d{2}:\d{2} [A-Z]{2,5} \d{4}\b""") to "<date>",
        // PDF metadata (creation time and document id)
        Regex("""/(CreationDate|ModDate)\s*\(D:[^)]*\)""") to "/$1(<pdf-date>)",
        Regex("""/ID\s*\[<[0-9a-fA-F]*>\s*<[0-9a-fA-F]*>]""") to "/ID [<pdf-id>]",
        // PDF font subset tags (6 random capital letters, e.g. /BaseFont/ZROWLM+OpenSans-Regular)
        Regex("""(/(?:BaseFont|FontName)\s*/)[A-Z]{6}\+""") to "$1<subset>+",
        // Windows line endings
        Regex("\r\n") to "\n",
    )

    // Search columns come from Class.declaredMethods, whose order changes between JVM runs: sort them
    private val searchFields = Regex("""(const fields = )\[([^\]]*)]""")
    private val searchNote = Regex("""(Keresés a következő oszlopokon: )(.*?)( \(fuzzy)""")
    // Thymeleaf writes the attributes of th:checked / th:disabled (and the other boolean attribute processors, which
    // share one precedence) in an order (and with whitespace) that changes between JVM runs, e.g.
    // `checked="checked" disabled="disabled"` vs `disabled="disabled" checked="checked"`: move them, sorted, to the
    // end of the tag
    private val tag = Regex("""<[a-zA-Z][^<>]*>""")
    private val booleanAttribute =
        Regex("""\s+(checked|disabled|selected|readonly|required|multiple|hidden|autofocus|novalidate|formnovalidate)="\1"""")

    fun normalize(content: String): String {
        var result = replacements.fold(content) { acc, (regex, replacement) -> regex.replace(acc, replacement) }
        result = searchFields.replace(result) { m ->
            m.groupValues[1] + "[" + m.groupValues[2].split(",").map { it.trim() }.sorted().joinToString(",") + "]"
        }
        result = searchNote.replace(result) { m ->
            m.groupValues[1] + m.groupValues[2].split(", ").sorted().joinToString(", ") + m.groupValues[3]
        }
        return tag.replace(result) { m -> sortBooleanAttributes(m.value) }
    }

    private fun sortBooleanAttributes(tag: String): String {
        val attributes = booleanAttribute.findAll(tag).map { it.groupValues[1] }.toList()
        if (attributes.isEmpty()) return tag
        val close = if (tag.endsWith("/>")) "/>" else ">"
        val rest = booleanAttribute.replace(tag.removeSuffix(close), "").trimEnd()
        return rest + attributes.sorted().joinToString("") { " $it=\"$it\"" } + close
    }
}
