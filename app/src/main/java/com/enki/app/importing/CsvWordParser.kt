package com.enki.app.importing

import com.enki.app.data.ValidatedWordRow
import com.enki.app.data.naturalWordKey
import org.apache.commons.csv.CSVException
import org.apache.commons.csv.CSVFormat
import org.apache.commons.csv.CSVParser
import org.apache.commons.csv.CSVRecord
import java.io.IOException
import java.io.InputStream
import java.io.UncheckedIOException

data class ParseResult(val rows: List<ValidatedWordRow>, val errors: List<CsvError>)

data class CsvError(val row: Long, val column: String?, val message: String)

/** Parses an RFC4180 UTF-8 file into validated rows, accumulating every locatable error. */
class CsvWordParser {
    private val format = CSVFormat.RFC4180.builder().setHeader().setSkipHeaderRecord(true).get()

    fun parse(input: InputStream): ParseResult {
        val errors = mutableListOf<CsvError>()
        try {
            CSVParser.parse(input, Charsets.UTF_8, format).use { parser ->
                errors += headerErrors(parser.headerNames)
                if (errors.isNotEmpty()) return ParseResult(emptyList(), errors)

                val rows = mutableListOf<ValidatedWordRow>()
                val firstRowByKey = HashMap<String, Long>()
                for (record in parser) {
                    val row = record.recordNumber + 1 // the header occupies row 1
                    val cells = CsvColumns.HEADERS.associateWith { cell(record, it) }
                    val blanks = CsvColumns.HEADERS.filter { cells[it]!!.trim().isEmpty() }
                    blanks.forEach { errors += CsvError(row, it, "必填列为空") }

                    val partOfSpeech = cells[CsvColumns.PART_OF_SPEECH]!!
                    if (partOfSpeech.trim().isNotEmpty() && partOfSpeech !in CsvColumns.PARTS_OF_SPEECH) {
                        errors += CsvError(row, CsvColumns.PART_OF_SPEECH, "词性不在内置词性表")
                    }

                    errors += duplicateOptions(row, CsvColumns.SIDE_1_GROUP, cells, "单词选项必须两两不同")
                    errors += duplicateOptions(row, CsvColumns.SIDE_2_GROUP, cells, "释义选项必须两两不同")

                    if (KEY_COLUMNS.none { it in blanks }) {
                        val key = naturalWordKey(
                            cells[CsvColumns.SIDE_1]!!,
                            cells[CsvColumns.SIDE_2]!!,
                            cells[CsvColumns.PART_OF_SPEECH]!!,
                        )
                        val firstRow = firstRowByKey.putIfAbsent(key, row)
                        if (firstRow != null) errors += CsvError(row, null, "自然键重复：与第 $firstRow 行相同")
                    }

                    rows += ValidatedWordRow(
                        side1 = cells[CsvColumns.SIDE_1]!!,
                        side2 = cells[CsvColumns.SIDE_2]!!,
                        partOfSpeech = cells[CsvColumns.PART_OF_SPEECH]!!,
                        examples = listOf(cells[CsvColumns.EXAMPLE_1]!!, cells[CsvColumns.EXAMPLE_2]!!, cells[CsvColumns.EXAMPLE_3]!!),
                        side1Distractors = listOf(cells[CsvColumns.SIDE_1_OPTION_B]!!, cells[CsvColumns.SIDE_1_OPTION_C]!!, cells[CsvColumns.SIDE_1_OPTION_D]!!),
                        side2Distractors = listOf(cells[CsvColumns.SIDE_2_OPTION_B]!!, cells[CsvColumns.SIDE_2_OPTION_C]!!, cells[CsvColumns.SIDE_2_OPTION_D]!!),
                    )
                }
                return if (errors.isEmpty()) ParseResult(rows, emptyList()) else ParseResult(emptyList(), errors)
            }
        } catch (e: IOException) {
            errors += syntaxError(e)
        } catch (e: UncheckedIOException) {
            errors += syntaxError(e)
        } catch (e: CSVException) {
            errors += syntaxError(e)
        }
        return ParseResult(emptyList(), errors)
    }

    private fun headerErrors(headerNames: List<String>): List<CsvError> {
        val errors = mutableListOf<CsvError>()
        val present = headerNames.toSet()
        CsvColumns.HEADERS.filter { it !in present }.forEach { errors += CsvError(1, it, "表头缺少必需列") }
        headerNames.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            .forEach { errors += CsvError(1, it, "表头列名重复") }
        return errors
    }

    private fun cell(record: CSVRecord, column: String): String = if (record.isSet(column)) record.get(column) else ""

    /** Flags each later column whose trimmed value repeats an earlier column of the group. */
    private fun duplicateOptions(row: Long, group: List<String>, cells: Map<String, String>, message: String): List<CsvError> {
        if (group.any { cells[it]!!.trim().isEmpty() }) return emptyList() // blanks already reported
        val errors = mutableListOf<CsvError>()
        val seen = HashSet<String>()
        for (column in group) {
            if (!seen.add(cells[column]!!.trim())) errors += CsvError(row, column, message)
        }
        return errors
    }

    /** Converts a tokenizer failure into a located error; `(startline N)` carries the record's physical line. */
    private fun syntaxError(error: Exception): CsvError {
        val message = error.cause?.message ?: error.message ?: ""
        val match = START_LINE.find(message)
        val row = match?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val text = if (match != null) message.substring(match.value.length).trim() else message
        return CsvError(row, null, "CSV 格式错误：$text")
    }

    private companion object {
        val KEY_COLUMNS = listOf(CsvColumns.SIDE_1, CsvColumns.SIDE_2, CsvColumns.PART_OF_SPEECH)
        val START_LINE = Regex("""^\(startline (\d+)\)\s*""")
    }
}
