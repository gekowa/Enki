package com.enki.app.ui.importing

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.enki.app.data.ImportSummary
import com.enki.app.importing.CsvImporter
import com.enki.app.importing.ImportHttpServer
import com.enki.app.importing.ImportResult
import com.enki.app.importing.LanAddressProvider
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ImportUiState {
    /** Server off; nothing started (or stopped) yet. */
    data object Idle : ImportUiState

    /** API 37+ and ACCESS_LOCAL_NETWORK is missing; the fragment must request it now. */
    data object PermissionRequired : ImportUiState

    /** The user denied the permission; no server was ever started. */
    data object PermissionDenied : ImportUiState

    /** No site-local IPv4 address; the server never started. */
    data object NoLanAddress : ImportUiState

    /** The server failed to start (e.g. bind failure); retrying is allowed. */
    data object StartFailed : ImportUiState

    /** Server up; any device on the LAN can upload while this state is shown. */
    data class Listening(val urls: List<String>) : ImportUiState

    /** A successful upload; the server is already stopped. */
    data class Imported(val summary: ImportSummary) : ImportUiState
}

/**
 * Owns the temporary upload server. It starts only after 开始接收 (plus the API 37
 * permission grant), stops on user stop, lifecycle stop, successful import, and
 * [onCleared], and never outlives the import page.
 *
 * [serverFactory] is the test seam: tests can count constructions or inject failures
 * while production always builds the real [ImportHttpServer].
 */
class ImportViewModel(
    private val importer: CsvImporter,
    private val lanAddresses: () -> List<String> = { LanAddressProvider.ipv4Addresses() },
    private val hasPermission: () -> Boolean,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
    private val serverFactory: (Int, suspend (InputStream, Long) -> ImportResult) -> ImportHttpServer =
        { port, upload -> ImportHttpServer(port, upload) },
) : ViewModel() {
    private val _uiState = MutableStateFlow<ImportUiState>(ImportUiState.Idle)
    val uiState: StateFlow<ImportUiState> = _uiState.asStateFlow()

    /** Touched from HTTP handler threads and coroutines; visibility matters. */
    @Volatile
    private var server: ImportHttpServer? = null

    /** Set on the caller's thread before the IO launch, so a double tap creates at most one server. */
    private val starting = AtomicBoolean(false)

    /** Bumped by every stop; an in-flight start that sees a new generation kills its own server. */
    private val generation = AtomicInteger(0)

    /** Single entry point; on API 37+ without the permission this only flags the request state. */
    fun onStartClicked() {
        if (sdkInt >= API_LOCAL_NETWORK && !hasPermission()) {
            _uiState.value = ImportUiState.PermissionRequired
            return
        }
        startServer()
    }

    /** Fragment callback for the ACCESS_LOCAL_NETWORK request result. */
    fun onPermissionResult(granted: Boolean) {
        if (granted) startServer() else _uiState.value = ImportUiState.PermissionDenied
    }

    /** User tap on 停止接收 and every fragment onStop land here. */
    fun stopListening() {
        generation.incrementAndGet()
        stopServer()
        if (_uiState.value is ImportUiState.Listening) _uiState.value = ImportUiState.Idle
    }

    private fun startServer() {
        // server != null covers "already listening"; the CAS makes a racing second tap a no-op.
        if (server != null || !starting.compareAndSet(false, true)) return
        val startGeneration = generation.get()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val addresses = lanAddresses()
                if (addresses.isEmpty()) {
                    _uiState.value = ImportUiState.NoLanAddress
                    return@launch
                }
                val newServer = serverFactory(0, ::upload)
                newServer.start()
                // Publish before re-checking: a stop that raced the start now sees (and stops)
                // this server, and a stop that won the race is detected by the generation.
                server = newServer
                if (generation.get() != startGeneration) {
                    stopServer()
                    return@launch
                }
                _uiState.value =
                    ImportUiState.Listening(addresses.map { "http://$it:${newServer.listeningPort}" })
            } catch (t: Exception) {
                if (generation.get() == startGeneration) _uiState.value = ImportUiState.StartFailed
            } finally {
                starting.set(false)
            }
        }
    }

    /** Runs on an HTTP handler thread; a successful import shows counts and closes the server. */
    private suspend fun upload(input: InputStream, contentLength: Long): ImportResult =
        importer.import(input, contentLength).also { result ->
            if (result is ImportResult.Success) {
                _uiState.value = ImportUiState.Imported(result.summary)
                stopAfterResponse()
            }
        }

    /**
     * ponytail: NanoHTTPD has no post-response hook, and stopping from inside the upload
     * handler cuts the uploader's summary page mid-response. A short grace delay stops the
     * server right after the page flushes; user stop, onStop, and onCleared bound the rest.
     */
    private fun stopAfterResponse() {
        val target = server ?: return
        viewModelScope.launch(Dispatchers.IO) {
            delay(RESPONSE_GRACE_MS)
            if (server === target) stopServer()
        }
    }

    private fun stopServer() {
        server?.stop()
        server = null
    }

    override fun onCleared() {
        generation.incrementAndGet()
        stopServer()
        super.onCleared()
    }

    private companion object {
        /** ACCESS_LOCAL_NETWORK enforcement begins on API 37 (Android 17). */
        const val API_LOCAL_NETWORK = 37
        const val RESPONSE_GRACE_MS = 500L
    }
}
