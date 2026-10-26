package com.enki.app.ui.completion

import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.enki.app.EnkiApplication
import com.enki.app.R
import com.enki.app.databinding.FragmentCompletionBinding
import com.enki.app.ui.common.EnkiViewModelFactory
import com.enki.app.ui.study.StudyFragment
import com.enki.app.ui.study.StudyMode
import kotlinx.coroutines.launch

/**
 * Renders the settled result exactly as stored and never recomputes it. Finish returns
 * Home without touching the database, so no second result can ever be created.
 */
class CompletionFragment : Fragment(R.layout.fragment_completion) {

    /** Test seam: set by a FragmentFactory before onCreate to inject seeded dependencies. */
    var viewModelFactory: ViewModelProvider.Factory? = null

    private val viewModel: CompletionViewModel by viewModels {
        viewModelFactory ?: defaultFactory()
    }

    private var binding: FragmentCompletionBinding? = null

    private fun defaultFactory(): ViewModelProvider.Factory {
        val container = (requireActivity().application as EnkiApplication).appContainer
        return EnkiViewModelFactory(
            container.studyRepository,
            container.settingsRepository,
            container.historyRepository,
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentCompletionBinding.bind(view)
        this.binding = binding
        binding.completionFinish.setOnClickListener {
            findNavController().popBackStack(R.id.homeFragment, false)
        }
        binding.completionExtra.setOnClickListener { viewModel.onExtraPracticeClicked() }
        viewLifecycleOwner.lifecycleScope.launch { viewModel.uiState.collect(::render) }
        viewLifecycleOwner.lifecycleScope.launch {
            for (event in viewModel.navigation) {
                findNavController().navigate(
                    R.id.studyFragment,
                    bundleOf(StudyFragment.ARG_MODE to StudyMode.EXTRA.name),
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Returning from extra practice refreshes the suggested extra count.
        viewModel.refresh()
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    private fun render(state: CompletionUiState) {
        val binding = binding ?: return
        binding.completionExtra.isVisible = !state.loading && state.extraCount > 0
        binding.completionExtra.text = getString(R.string.completion_extra_format, state.extraCount)
        val result = state.result ?: return
        val stars = result.stars ?: return
        val correct = result.correctCount ?: return
        val planned = result.plannedCount ?: return
        val percentage = result.percentage ?: return
        binding.completionStars.text = "★".repeat(stars) + "☆".repeat(5 - stars)
        binding.completionScore.text = getString(R.string.completion_score_format, correct, planned)
        binding.completionPercent.text = getString(R.string.completion_percent_format, percentage)
    }
}
