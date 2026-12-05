package hu.bme.sch.cmsch.admin

import tools.jackson.core.JsonGenerator
import tools.jackson.core.JsonParser
import tools.jackson.core.StreamWriteFeature
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.SerializationContext
import tools.jackson.databind.ValueDeserializer
import tools.jackson.databind.ValueSerializer
import tools.jackson.databind.module.SimpleModule
import tools.jackson.dataformat.csv.CsvMapper
import tools.jackson.dataformat.csv.CsvReadFeature
import tools.jackson.dataformat.csv.CsvSchema
import tools.jackson.module.kotlin.kotlinModule
import java.io.InputStream
import java.io.OutputStream
import kotlin.reflect.KClass
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.memberProperties

private val CSV_FORMULA_TRIGGERS = charArrayOf('=', '+', '-', '@', '\t', '\r')

/**
 * Prefixes cells that a spreadsheet program would evaluate as a formula with `'`, so exported user input stays text.
 */
fun neutralizeCsvFormula(value: String): String =
    if (value.isNotEmpty() && value[0] in CSV_FORMULA_TRIGGERS) "'$value" else value

/** Reverses [neutralizeCsvFormula], so exported files can be imported again unchanged. */
fun restoreCsvFormula(value: String): String =
    if (value.length > 1 && value[0] == '\'' && value[1] in CSV_FORMULA_TRIGGERS) value.substring(1) else value

private val csvFormulaModule = SimpleModule("CsvFormulaModule")
    .addSerializer(String::class.java, object : ValueSerializer<String>() {
        override fun serialize(value: String, gen: JsonGenerator, ctxt: SerializationContext) {
            gen.writeString(neutralizeCsvFormula(value))
        }
    })
    .addDeserializer(String::class.java, object : ValueDeserializer<String>() {
        override fun deserialize(p: JsonParser, ctxt: DeserializationContext): String =
            restoreCsvFormula(p.valueAsString ?: p.text)
    })

class CsvParserUtil<T : Any>(private val type: KClass<T>) {

    private val mapper = CsvMapper.builder()
        .addModule(kotlinModule { })
        .addModule(csvFormulaModule)
        .disable(CsvReadFeature.FAIL_ON_MISSING_HEADER_COLUMNS)
        .disable(CsvReadFeature.FAIL_ON_MISSING_COLUMNS)
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .enable(StreamWriteFeature.IGNORE_UNKNOWN)
        .build()

    private val writerSchema: CsvSchema

    init {
        val importFields = type.memberProperties.filter { it.findAnnotation<ImportFormat>() != null }

        val schemaBuilder = CsvSchema.builder()
        for (field in importFields) {
            schemaBuilder.addColumn(field.name)
        }
        writerSchema = schemaBuilder.build()
            .withColumnSeparator(',')
            .withEscapeChar('\\')
            .withHeader()
    }

    private val readerSchema: CsvSchema

    init {
        val schemaBuilder = CsvSchema.builder()
        val importFields = type.memberProperties.filter { it.findAnnotation<ImportFormat>() != null }

        for (field in importFields) {
            schemaBuilder.addColumn(field.name)
        }
        readerSchema = schemaBuilder.setReorderColumns(true).build()
            .withColumnSeparator(',')
            .withEscapeChar('\\')
            .withHeader()
    }

    fun exportToCsv(data: List<T>, outputStream: OutputStream) {
        val writer = mapper.writerFor(object : TypeReference<List<T>>() {}).with(writerSchema)
        return writer.writeValue(outputStream, data)
    }

    fun importFromCsv(inputStream: InputStream): MutableList<T> {
        val reader = mapper.readerFor(type.java).with(readerSchema)
        return reader.readValues<T>(inputStream).readAll()
    }

}
