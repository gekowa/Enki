package com.enki.app.ui.history

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.enki.app.EnkiApplication
import com.enki.app.R
import com.enki.app.databinding.FragmentHistoryBinding
import com.enki.app.ui.common.EnkiViewModelFactory
import kotlinx.coroutines.launch

/** Renders the current month plus the seven-day summary; all reads stay in [HistoryViewModel]. */
class HistoryFragment : Fragment(R.layout.fragment_history) {

    /** Test seam: set by a FragmentFactory before onCreate to inject seeded dependencies. */
    var viewModelFactory: ViewModelProvider.Factory? = null

    private val viewModel: HistoryViewModel by viewModels {
        viewModelFactory ?: defaultFactory()
    }

    private var binding: FragmentHistoryBinding? = null

    private fun defaultFactory(): ViewModelProvider.Factory {
        val container = (requireActivity().application as EnkiApplication).appContainer
        return EnkiViewModelFactory(container.studyRepository, container.settingsRepository, container.historyRepository)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentHistoryBinding.bind(view)
        this.binding = binding
        val adapter = HistoryAdapter()
        binding.historyList.layoutManager = LinearLayoutManager(requireContext())
        binding.historyList.adapter = adapter
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.uiState.collect { state ->
                adapter.submitList(state.rows)
                binding.historySummary.text = getString(
                    R.string.history_summary_format,
                    state.summary.averagePercentage,
                    state.summary.completedDays,
                )
            }
        }
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }
}
