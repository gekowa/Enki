package com.enki.app.importing

import androidx.test.core.app.ApplicationProvider
import com.enki.app.data.ImportSummary
import com.enki.app.data.WordRepository
import com.enki.app.data.db.EnkiDatabase
import com.enki.app.data.db.WordDao
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Robolectric 4.16 supports up to SDK 36; app targets 37
class CsvImporterTest {
    private lateinit var database: EnkiDatabase
    private lateinit var wordDao: WordDao
    private lateinit var cacheDirectory: File
    private lateinit var importer: CsvImporter

    @Before fun setUp() {
        database = EnkiDatabase.inMemory(ApplicationProvider.getApplicationContext())
        wordDao = database.wordDao()
        cacheDirectory = createTempDirectory("enki-import-test").toFile()
        importer = CsvImporter(WordRepository(database), cacheDirectory)
    }

    @After fun tearDown() {
        database.close()
        cacheDirectory.deleteRecursively()
    }

    @Test fun importsValidFileAndCreatesCards() = runTest {
        val csv = validCsv()

        val result = importer.import(csv.byteInputStream(), csv.length.toLong())

        assertThat(result).isEqualTo(
            ImportResult.Success(ImportSummary(added = 2, updated = 0, unchanged = 0, cardsCreated = 4)),
        )
        assertThat(wordDao.count()).isEqualTo(2)
    }

    @Test fun writesNothingWhenAnyRowInvalid() = runTest {
        val csv = validCsv() + "battery,电池；蓄电池,n.,b1,b2,,d1,d2,d3,w1,w2,w3\n"

        val result = importer.import(csv.byteInputStream(), contentLength = -1)

        assertThat(result).isEqualTo(
            ImportResult.Failure(listOf(CsvError(row = 4, column = "EXAMPLE_3", message = "必填列为空"))),
        )
        assertThat(wordDao.count()).isEqualTo(0)
    }

    @Test fun rejectsKnownOversizeContentLengthWithoutReading() = runTest {
        val unreadable = object : InputStream() {
            override fun read(): Int = throw IllegalStateException("known oversize upload must not be read")
        }

        val result = importer.import(unreadable, CsvImporter.MAX_UPLOAD_BYTES + 1)

        assertThat(result).isEqualTo(
            ImportResult.Failure(listOf(CsvError(row = 0, column = null, message = "文件超过 20 MiB 上限"))),
        )
        assertThat(cacheDirectory.listFiles()!!).isEmpty()
    }

    @Test fun rejectsStreamedInputExceedingLimitWhenLengthUnknown() = runTest {
        val bytes = ByteArray(CsvImporter.MAX_UPLOAD_BYTES.toInt() + 2)

        val result = importer.import(ByteArrayInputStream(bytes), contentLength = -1)

        assertThat(result).isEqualTo(
            ImportResult.Failure(listOf(CsvError(row = 0, column = null, message = "文件超过 20 MiB 上限"))),
        )
        assertThat(wordDao.count()).isEqualTo(0)
        assertThat(cacheDirectory.listFiles()!!).isEmpty()
    }

    @Test fun deletesCacheFileAfterSuccessAndFailure() = runTest {
        importer.import(validCsv().byteInputStream(), validCsv().length.toLong())
        importer.import(sampleRow.byteInputStream(), contentLength = -1) // header-less file fails parsing

        assertThat(cacheDirectory.listFiles()!!).isEmpty()
    }

    @Test fun failsImportOnUnterminatedQuoteWithoutWriting() = runTest {
        val csv = listOf(header, sampleRow, "battery,\"电池；蓄电池").joinToString("\n") + "\n"

        val result = importer.import(csv.byteInputStream(), contentLength = -1)

        assertThat(result).isEqualTo(
            ImportResult.Failure(
                listOf(CsvError(row = 3, column = null, message = "CSV 格式错误：EOF reached before encapsulated token finished")),
            ),
        )
        assertThat(wordDao.count()).isEqualTo(0)
        assertThat(cacheDirectory.listFiles()!!).isEmpty()
    }

    private val header =
        "SIDE_1,SIDE_2,PART_OF_SPEECH,EXAMPLE_1,EXAMPLE_2,EXAMPLE_3," +
            "SIDE_1_OPTION_B,SIDE_1_OPTION_C,SIDE_1_OPTION_D,SIDE_2_OPTION_B,SIDE_2_OPTION_C,SIDE_2_OPTION_D"

    private val sampleRow =
        "abandon,放弃；抛弃,v.,They had to abandon the plan.,The crew abandoned the ship.,He abandoned hope.," +
            "retain,gather,avoid,保留；维持,聚集；收集,避免；躲开"

    private val quotedRow = "\"war, and peace\",\"战争\n与和平\",n.,e1,e2,e3,d1,d2,d3,w1,w2,w3"

    private fun validCsv() = (listOf(header, sampleRow, quotedRow).joinToString("\n") + "\n")
}
