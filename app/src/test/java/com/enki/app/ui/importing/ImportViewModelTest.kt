package com.enki.app.ui.importing

import androidx.test.core.app.ApplicationProvider
import com.enki.app.data.ImportSummary
import com.enki.app.data.WordRepository
import com.enki.app.data.db.EnkiDatabase
import com.enki.app.importing.CsvImporter
import com.enki.app.importing.ImportHttpServer
import com.enki.app.importing.ImportResult
import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Robolectric 4.16 supports up to SDK 36; app targets 37
class ImportViewModelTest {
    private lateinit var database: EnkiDatabase
    private lateinit var importer: CsvImporter
    private val viewModels = mutableListOf<ImportViewModel>()

    @OptIn(ExperimentalCoroutinesApi::class)
    @Before fun setUp() {
        database = EnkiDatabase.inMemory(ApplicationProvider.getApplicationContext())
        importer = CsvImporter(WordRepository(database), createTempDirectory().toFile())
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @After fun tearDown() {
        viewModels.forEach(ImportViewModel::stopListening)
        Dispatchers.resetMain()
        database.close()
    }

    @Test fun noLanAddressShowsErrorAndNeverStartsServer() {
        val viewModel = viewModel(lanAddresses = { emptyList() })

        viewModel.onStartClicked()

        assertThat(awaitUntil(viewModel) { it is ImportUiState.NoLanAddress })
            .isEqualTo(ImportUiState.NoLanAddress)
    }

    @Test fun api37WithoutPermissionFlagsRequestInsteadOfStarting() {
        val viewModel = viewModel(hasPermission = { false }, sdkInt = 37)

        viewModel.onStartClicked()

        assertThat(viewModel.uiState.value).isEqualTo(ImportUiState.PermissionRequired)
    }

    @Test fun permissionDenialKeepsServerOff() {
        val viewModel = viewModel(hasPermission = { false }, sdkInt = 37)
        viewModel.onStartClicked()

        viewModel.onPermissionResult(granted = false)

        assertThat(viewModel.uiState.value).isEqualTo(ImportUiState.PermissionDenied)
    }

    @Test fun denialThenRestartAsksAgainAndGrantStillStartsServer() {
        val viewModel = viewModel(hasPermission = { false }, sdkInt = 37)
        viewModel.onStartClicked()
        assertThat(viewModel.uiState.value).isEqualTo(ImportUiState.PermissionRequired)
        viewModel.onPermissionResult(granted = false)
        assertThat(viewModel.uiState.value).isEqualTo(ImportUiState.PermissionDenied)

        viewModel.onStartClicked()

        assertThat(viewModel.uiState.value).isEqualTo(ImportUiState.PermissionRequired)
        viewModel.onPermissionResult(granted = true)
        val listening = awaitUntil(viewModel) { it is ImportUiState.Listening } as ImportUiState.Listening
        assertThat(listening.urls.single()).startsWith("http://192.168.1.5:")
    }

    @Test fun grantedPermissionStartsServerAndShowsAddress() {
        val viewModel = viewModel(hasPermission = { false }, sdkInt = 37)
        viewModel.onStartClicked()

        viewModel.onPermissionResult(granted = true)
        val listening = awaitUntil(viewModel) { it is ImportUiState.Listening } as ImportUiState.Listening

        assertThat(listening.urls).hasSize(1)
        assertThat(listening.urls.single()).startsWith("http://192.168.1.5:")
        assertThat(get(listening.urls.single(), "/health")).isEqualTo("ok")
    }

    @Test fun olderApiStartsDirectlyWithoutAskingPermission() {
        val viewModel = viewModel(hasPermission = { false }, sdkInt = 36)

        viewModel.onStartClicked()
        val listening = awaitUntil(viewModel) { it is ImportUiState.Listening } as ImportUiState.Listening

        assertThat(listening.urls.single()).startsWith("http://192.168.1.5:")
    }

    @Test fun stopReturnsToIdleAndRefusesFurtherConnections() {
        val viewModel = viewModel()
        viewModel.onStartClicked()
        val listening = awaitUntil(viewModel) { it is ImportUiState.Listening } as ImportUiState.Listening
        assertThat(get(listening.urls.single(), "/health")).isEqualTo("ok")

        viewModel.stopListening()

        assertThat(viewModel.uiState.value).isEqualTo(ImportUiState.Idle)
        assertThat(refused(listening.urls.single())).isTrue()
    }

    @Test fun successfulImportStopsServerAndShowsCounts() {
        val viewModel = viewModel()
        viewModel.onStartClicked()
        val listening = awaitUntil(viewModel) { it is ImportUiState.Listening } as ImportUiState.Listening
        val url = listening.urls.single()

        val reply = post(url, "/upload", csvUpload())

        assertThat(reply.status).isEqualTo(200)
        val imported = awaitUntil(viewModel) { it is ImportUiState.Imported } as ImportUiState.Imported
        assertThat(imported.summary).isEqualTo(ImportSummary(added = 1, updated = 0, unchanged = 0, cardsCreated = 2))
        assertThat(viewModel.uiState.value).isNotInstanceOf(ImportUiState.Listening::class.java)
        assertThat(eventuallyRefused(url)).isTrue()
    }

    @Test fun doubleTapStartCreatesExactlyOneServerAndStopMakesItUnreachable() {
        val created = mutableListOf<ImportHttpServer>()
        val viewModel = countingViewModel(created)

        // Two rapid taps before the IO start can land; the in-flight guard must collapse them.
        viewModel.onStartClicked()
        viewModel.onStartClicked()

        val listening = awaitUntil(viewModel) { it is ImportUiState.Listening } as ImportUiState.Listening
        assertThat(created).hasSize(1)
        assertThat(get(listening.urls.single(), "/health")).isEqualTo("ok")

        viewModel.stopListening()

        assertThat(viewModel.uiState.value).isEqualTo(ImportUiState.Idle)
        assertThat(refused(listening.urls.single())).isTrue()
    }

    @Test fun stopWhileStartingLeavesNoReachableServer() {
        val created = mutableListOf<ImportHttpServer>()
        val viewModel = countingViewModel(created)

        viewModel.onStartClicked()
        viewModel.stopListening() // races the in-flight start; the generation check must kill it

        // Whatever the race produced, no server may stay reachable and no Listening state.
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline && created.isEmpty()) Thread.sleep(10)
        assertThat(viewModel.uiState.value).isNotInstanceOf(ImportUiState.Listening::class.java)
        created.forEach { server ->
            val port = server.listeningPort
            if (port > 0) assertThat(refused("http://127.0.0.1:$port")).isTrue()
        }
    }

    @Test fun startFailureResetsInFlightAndAllowsRetry() {
        val created = mutableListOf<ImportHttpServer>()
        var failNextConstruction = true
        val viewModel = ImportViewModel(
            importer,
            lanAddresses = { listOf("192.168.1.5") },
            hasPermission = { true },
            sdkInt = 36,
            serverFactory = { port, upload ->
                if (failNextConstruction) {
                    failNextConstruction = false
                    throw IOException("bind failed")
                }
                ImportHttpServer(port, upload).also(created::add)
            },
        ).also(viewModels::add)

        viewModel.onStartClicked()

        assertThat(awaitUntil(viewModel) { it is ImportUiState.StartFailed })
            .isEqualTo(ImportUiState.StartFailed)

        viewModel.onStartClicked() // the in-flight flag must have been reset

        val listening = awaitUntil(viewModel) { it is ImportUiState.Listening } as ImportUiState.Listening
        assertThat(created).hasSize(1)
        assertThat(get(listening.urls.single(), "/health")).isEqualTo("ok")
    }

    private fun viewModel(
        lanAddresses: () -> List<String> = { listOf("192.168.1.5") },
        hasPermission: () -> Boolean = { true },
        sdkInt: Int = 36,
    ): ImportViewModel =
        ImportViewModel(importer, lanAddresses, hasPermission, sdkInt).also(viewModels::add)

    private fun countingViewModel(
        created: MutableList<ImportHttpServer>,
    ): ImportViewModel =
        ImportViewModel(
            importer,
            lanAddresses = { listOf("192.168.1.5") },
            hasPermission = { true },
            sdkInt = 36,
            serverFactory = { port, upload -> ImportHttpServer(port, upload).also(created::add) },
        ).also(viewModels::add)

    private fun awaitUntil(
        viewModel: ImportViewModel,
        predicate: (ImportUiState) -> Boolean,
    ): ImportUiState {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            val state = viewModel.uiState.value
            if (predicate(state)) return state
            Thread.sleep(10)
        }
        error("state never reached; last=${viewModel.uiState.value}")
    }

    // ---- tiny HTTP + multipart helpers (no client library in the dependency set) ----

    private class Reply(val status: Int, val body: String)

    /** The advertised LAN IP is not routable on the test host; NanoHTTPD binds all interfaces. */
    private fun loopback(url: String): String = "http://127.0.0.1:" + url.substringAfterLast(':')

    private fun get(url: String, path: String): String = request("GET", loopback(url), path).body

    private fun refused(url: String): Boolean = try {
        request("GET", loopback(url), "/health")
        false
    } catch (e: IOException) {
        true
    }

    /** The auto-stop lands shortly after the summary response flushes. */
    private fun eventuallyRefused(url: String): Boolean {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            if (refused(url)) return true
            Thread.sleep(50)
        }
        return false
    }

    private fun post(url: String, path: String, body: ByteArray): Reply =
        request("POST", loopback(url), path, body, "multipart/form-data; boundary=$BOUNDARY")

    private fun request(
        method: String,
        baseUrl: String,
        path: String,
        body: ByteArray? = null,
        contentType: String? = null,
    ): Reply {
        val conn = URL("$baseUrl$path").openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 5_000
        conn.readTimeout = 5_000
        contentType?.let { conn.setRequestProperty("Content-Type", it) }
        body?.let {
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(it.size)
            conn.outputStream.use { out -> out.write(it) }
        }
        val status = conn.responseCode
        val text = (if (status < 400) conn.inputStream else conn.errorStream)
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        conn.disconnect()
        return Reply(status, text)
    }

    private val csvHeader =
        "SIDE_1,SIDE_2,PART_OF_SPEECH,EXAMPLE_1,EXAMPLE_2,EXAMPLE_3," +
            "SIDE_1_OPTION_B,SIDE_1_OPTION_C,SIDE_1_OPTION_D,SIDE_2_OPTION_B,SIDE_2_OPTION_C,SIDE_2_OPTION_D"

    private val csvRow =
        "abandon,放弃；抛弃,v.,They had to abandon the plan.,The crew abandoned the ship.,He abandoned hope.," +
            "retain,gather,avoid,保留；维持,聚集；收集,避免；躲开"

    private fun csvUpload(): ByteArray {
        val out = ByteArrayOutputStream()
        val csv = "$csvHeader\n$csvRow\n".toByteArray(Charsets.UTF_8)
        out.write("--$BOUNDARY\r\n".toByteArray(Charsets.UTF_8))
        out.write(
            ("Content-Disposition: form-data; name=\"file\"; filename=\"words.csv\"\r\n" +
                "Content-Type: text/csv\r\n\r\n").toByteArray(Charsets.UTF_8),
        )
        out.write(csv)
        out.write("\r\n--$BOUNDARY--\r\n".toByteArray(Charsets.UTF_8))
        return out.toByteArray()
    }

    private companion object {
        const val BOUNDARY = "enki-import-vm-test"
    }
}
