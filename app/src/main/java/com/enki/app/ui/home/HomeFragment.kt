package com.enki.app.ui.home

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.enki.app.EnkiApplication
import com.enki.app.R
import com.enki.app.databinding.FragmentHomeBinding
import com.enki.app.ui.common.EnkiViewModelFactory
import kotlinx.coroutines.launch

/** Renders [HomeUiState] and forwards clicks; all repository reads stay in [HomeViewModel]. */
class HomeFragment : Fragment(R.layout.fragment_home) {

    /** Test seam: set by a FragmentFactory before onCreate to inject seeded dependencies. */
    var viewModelFactory: ViewModelProvider.Factory? = null

    private val viewModel: HomeViewModel by viewModels {
        viewModelFactory ?: defaultFactory()
    }

    private var binding: FragmentHomeBinding? = null

    private fun defaultFactory(): ViewModelProvider.Factory {
        val container = (requireActivity().application as EnkiApplication).appContainer
        return EnkiViewModelFactory(
            container.studyRepository,
            container.settingsRepository,
            container.historyRepository,
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentHomeBinding.bind(view)
        this.binding = binding
        binding.homeStart.setOnClickListener { viewModel.onStartClicked() }
        binding.homeHistory.setOnClickListener { findNavController().navigate(R.id.historyFragment) }
        binding.homeSettings.setOnClickListener { findNavController().navigate(R.id.settingsFragment) }
        viewLifecycleOwner.lifecycleScope.launch { viewModel.uiState.collect(::render) }
        viewLifecycleOwner.lifecycleScope.launch {
            for (event in viewModel.navigation) {
                findNavController().navigate(R.id.studyFragment)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Returning from study/completion/import must refresh counts and the resume flag.
        viewModel.refresh()
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    private fun render(state: HomeUiState) {
        val binding = binding ?: return
        val loaded = !state.loading
        binding.homeTarget.isVisible = loaded
        binding.homeTarget.text = getString(R.string.home_target_format, state.target)
        binding.homePlan.isVisible = loaded
        binding.homePlan.text = getString(R.string.home_plan_format, state.plannedCount)
        binding.homeDue.isVisible = loaded
        binding.homeDue.text = getString(R.string.home_due_format, state.dueCount)
        binding.homeNew.isVisible = loaded
        binding.homeNew.text = getString(R.string.home_new_format, state.newCount)
        binding.homeExtra.isVisible = loaded && state.extraDueCount > 0
        binding.homeExtra.text = getString(R.string.home_extra_format, state.extraDueCount)
        binding.homeSummary.isVisible = loaded
        binding.homeSummary.text = getString(
            R.string.history_summary_format,
            state.summary.averagePercentage,
            state.summary.completedDays,
        )
        binding.homeEmpty.isVisible =
            loaded && state.plannedCount == 0 && !state.resumed && !state.dayCompleted
        binding.homeDone.isVisible = state.dayCompleted
        binding.homeStart.isVisible =
            loaded && !state.dayCompleted && (state.resumed || state.plannedCount > 0)
        binding.homeStart.setText(if (state.resumed) R.string.home_resume else R.string.home_start)
    }
}
