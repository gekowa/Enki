package com.enki.app.ui.importing

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.enki.app.EnkiApplication
import com.enki.app.R
import com.enki.app.databinding.FragmentImportBinding
import com.enki.app.ui.common.EnkiViewModelFactory
import kotlinx.coroutines.launch

/**
 * The only screen that may run the LAN upload server. The permission is requested only
 * here and only after the user taps 开始接收 (API 37+); [onStop] always stops the server
 * and the keep-screen-on flag lives only while listening.
 */
class ImportFragment : Fragment(R.layout.fragment_import) {

    /** Test seam: set by a FragmentFactory before onCreate to inject seeded dependencies. */
    var viewModelFactory: ViewModelProvider.Factory? = null

    private val viewModel: ImportViewModel by viewModels {
        viewModelFactory ?: defaultFactory()
    }

    private var binding: FragmentImportBinding? = null

    /** True while the system permission dialog is up; reset in its result callback. */
    private var permissionRequestInFlight = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionRequestInFlight = false
        viewModel.onPermissionResult(granted)
    }

    private fun defaultFactory(): ViewModelProvider.Factory {
        val container = (requireActivity().application as EnkiApplication).appContainer
        return EnkiViewModelFactory(
            container.studyRepository,
            container.settingsRepository,
            container.historyRepository,
            csvImporter = container.csvImporter,
            permissionChecker = {
                ContextCompat.checkSelfPermission(
                    container.appContext,
                    Manifest.permission.ACCESS_LOCAL_NETWORK,
                ) == PackageManager.PERMISSION_GRANTED
            },
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentImportBinding.bind(view)
        this.binding = binding
        binding.importStart.setOnClickListener { onStartClicked() }
        binding.importStop.setOnClickListener { viewModel.stopListening() }
        viewLifecycleOwner.lifecycleScope.launch { viewModel.uiState.collect(::render) }
    }

    /**
     * The request is launched from the click path, not from render(): StateFlow dedups
     * equal data objects, so a second [ImportUiState.PermissionRequired] after a denial
     * would never re-emit to a collector. [ImportViewModel.onStartClicked] sets the state
     * synchronously, so reading `.value` right after the call is the testable contract.
     */
    private fun onStartClicked() {
        viewModel.onStartClicked()
        if (viewModel.uiState.value is ImportUiState.PermissionRequired && !permissionRequestInFlight) {
            permissionRequestInFlight = true
            permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    }

    override fun onStop() {
        // Leaving the page always closes the server, even mid-listen.
        viewModel.stopListening()
        clearKeepScreenOn()
        super.onStop()
    }

    override fun onDestroyView() {
        clearKeepScreenOn()
        binding = null
        super.onDestroyView()
    }

    private fun render(state: ImportUiState) {
        val binding = binding ?: return
        val listening = state is ImportUiState.Listening
        binding.importStart.isVisible = !listening
        binding.importStop.isVisible = listening
        requireActivity().window.setFlags(
            if (listening) WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else 0,
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
        )
        when (state) {
            ImportUiState.Idle -> binding.importStatus.setText(R.string.import_idle)
            ImportUiState.PermissionRequired -> binding.importStatus.setText(R.string.import_permission_rationale)
            ImportUiState.PermissionDenied -> binding.importStatus.setText(R.string.import_denied)
            ImportUiState.NoLanAddress -> binding.importStatus.setText(R.string.import_no_lan)
            ImportUiState.StartFailed -> binding.importStatus.setText(R.string.import_start_failed)
            is ImportUiState.Listening -> binding.importStatus.text = state.urls.joinToString("\n")
            is ImportUiState.Imported -> binding.importStatus.setText(R.string.import_stopped)
        }
        binding.importResult.isVisible = state is ImportUiState.Imported
        if (state is ImportUiState.Imported) {
            binding.importResult.text = getString(
                R.string.import_result_format,
                state.summary.added,
                state.summary.updated,
                state.summary.unchanged,
                state.summary.cardsCreated,
            )
        }
    }

    private fun clearKeepScreenOn() {
        requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}
