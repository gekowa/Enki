package com.enki.app.importing

import com.enki.app.data.ValidatedWordRow
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CsvWordParserTest {
    private val parser = CsvWordParser()

    @Test fun parsesValidTwoRowFileWithQuotedFields() {
        val result = parser.parse(validCsv().byteInputStream())

        assertThat(result.errors).isEmpty()
        assertThat(result.rows).containsExactly(
            ValidatedWordRow(
                side1 = "abandon",
                side2 = "放弃；抛弃",
                partOfSpeech = "v.",
                examples = listOf("They had to abandon the plan.", "The crew abandoned the ship.", "He abandoned hope."),
                side1Distractors = listOf("retain", "gather", "avoid"),
                side2Distractors = listOf("保留；维持", "聚集；收集", "避免；躲开"),
            ),
            ValidatedWordRow(
                side1 = "war, and peace",
                side2 = "战争\n与和平",
                partOfSpeech = "n.",
                examples = listOf("e1", "e2", "e3"),
                side1Distractors = listOf("d1", "d2", "d3"),
                side2Distractors = listOf("w1", "w2", "w3"),
            ),
        ).inOrder()
    }

    @Test fun reportsMissingHeaderColumn() {
        val csv = csvWithoutSide2OptionD()

        val result = parser.parse(csv.byteInputStream())

        assertThat(result.errors).containsExactly(CsvError(row = 1, column = "SIDE_2_OPTION_D", message = "表头缺少必需列"))
        assertThat(result.rows).isEmpty()
    }

    @Test fun reportsDuplicateHeaderColumn() {
        val csv = header + ",SIDE_1\n" + sampleRow + "\n"

        val result = parser.parse(csv.byteInputStream())

        assertThat(result.errors).containsExactly(CsvError(row = 1, column = "SIDE_1", message = "表头列名重复"))
        assertThat(result.rows).isEmpty()
    }

    @Test fun reportsBlankRequiredCellsWithRowAndColumn() {
        val blankExample2 = sampleRow.replace("The crew abandoned the ship.", "")
        val whitespaceSide1 = "  ,电池；蓄电池,n.,b1,b2,b3,d1,d2,d3,w1,w2,w3"
        val csv = listOf(header, blankExample2, whitespaceSide1).joinToString("\n") + "\n"

        val result = parser.parse(csv.byteInputStream())

        assertThat(result.errors).containsExactly(
            CsvError(row = 2, column = "EXAMPLE_2", message = "必填列为空"),
            CsvError(row = 3, column = "SIDE_1", message = "必填列为空"),
        ).inOrder()
    }

    @Test fun rejectsUnknownPartOfSpeech() {
        val csv = validCsv().replace(",v.,", ",xyz.,")

        val result = parser.parse(csv.byteInputStream())

        assertThat(result.errors).containsExactly(CsvError(row = 2, column = "PART_OF_SPEECH", message = "词性不在内置词性表"))
        assertThat(result.rows).isEmpty()
    }

    @Test fun rejectsDuplicateMeaningOptionWithLocation() {
        val csv = validCsv().replace("保留；维持", "放弃；抛弃")

        val result = parser.parse(csv.byteInputStream())

        assertThat(result.errors).containsExactly(
            CsvError(row = 2, column = "SIDE_2_OPTION_B", message = "释义选项必须两两不同"),
        )
    }

    @Test fun rejectsDuplicateWordOptionWithLocation() {
        val csv = validCsv().replace(",retain,", ",abandon,")

        val result = parser.parse(csv.byteInputStream())

        assertThat(result.errors).containsExactly(
            CsvError(row = 2, column = "SIDE_1_OPTION_B", message = "单词选项必须两两不同"),
        )
    }

    @Test fun comparesOptionsAfterTrimmingWhitespace() {
        val csv = listOf(header, sampleRow.replace("避免；躲开", " 保留；维持 ")).joinToString("\n") + "\n"

        val result = parser.parse(csv.byteInputStream())

        assertThat(result.errors).containsExactly(
            CsvError(row = 2, column = "SIDE_2_OPTION_D", message = "释义选项必须两两不同"),
        )
    }

    @Test fun rejectsDuplicateNaturalKeyWithinOneFile() {
        val csv = listOf(header, sampleRow, sampleRow).joinToString("\n") + "\n"

        val result = parser.parse(csv.byteInputStream())

        assertThat(result.errors).containsExactly(CsvError(row = 3, column = null, message = "自然键重复：与第 2 行相同"))
        assertThat(result.rows).isEmpty()
    }

    @Test fun returnsNoRowsWhenAnyRowInvalid() {
        val csv = listOf(header, sampleRow, quotedRow.replace("e2,", ",")).joinToString("\n") + "\n"

        val result = parser.parse(csv.byteInputStream())

        assertThat(result.errors).containsExactly(CsvError(row = 3, column = "EXAMPLE_2", message = "必填列为空"))
        assertThat(result.rows).isEmpty()
    }

    @Test fun convertsUnterminatedQuoteIntoLocatedSyntaxError() {
        val csv = listOf(header, sampleRow, "battery,\"电池；蓄电池").joinToString("\n") + "\n"

        val result = parser.parse(csv.byteInputStream())

        assertThat(result.errors).containsExactly(
            CsvError(row = 3, column = null, message = "CSV 格式错误：EOF reached before encapsulated token finished"),
        )
        assertThat(result.rows).isEmpty()
    }

    private val header =
        "SIDE_1,SIDE_2,PART_OF_SPEECH,EXAMPLE_1,EXAMPLE_2,EXAMPLE_3," +
            "SIDE_1_OPTION_B,SIDE_1_OPTION_C,SIDE_1_OPTION_D,SIDE_2_OPTION_B,SIDE_2_OPTION_C,SIDE_2_OPTION_D"

    private val sampleRow =
        "abandon,放弃；抛弃,v.,They had to abandon the plan.,The crew abandoned the ship.,He abandoned hope.," +
            "retain,gather,avoid,保留；维持,聚集；收集,避免；躲开"

    private val quotedRow = "\"war, and peace\",\"战争\n与和平\",n.,e1,e2,e3,d1,d2,d3,w1,w2,w3"

    private fun validCsv() = listOf(header, sampleRow, quotedRow).joinToString("\n") + "\n"

    private fun csvWithoutSide2OptionD() = listOf(
        header.replace(",SIDE_2_OPTION_D", ""),
        sampleRow.replace(",避免；躲开", ""),
        quotedRow.replace(",w3", ""),
    ).joinToString("\n") + "\n"
}
