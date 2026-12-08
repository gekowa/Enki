package com.enki.app.ui.study

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Button
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.enki.app.EnkiApplication
import com.enki.app.R
import com.enki.app.databinding.FragmentStudyBinding
import com.enki.app.study.SelfAssessment
import com.enki.app.ui.common.EnkiViewModelFactory
import com.enki.app.ui.common.Helvetica
import kotlinx.coroutines.launch

/** Renders [StudyUiState] and forwards clicks; all repository work stays in [StudyViewModel]. */
class StudyFragment : Fragment(R.layout.fragment_study) {

    /** Test seam: set by a FragmentFactory before onCreate to inject seeded dependencies. */
    var viewModelFactory: ViewModelProvider.Factory? = null

    private val viewModel: StudyViewModel by viewModels {
        viewModelFactory ?: defaultFactory()
    }

    private var binding: FragmentStudyBinding? = null

    /** Completion navigation runs once even if the collector sees Complete again. */
    private var navigatedOnComplete = false

    private val posButtons: List<Button>
        get() = binding!!.let {
            listOf(it.studyPos0, it.studyPos1, it.studyPos2, it.studyPos3)
        }

    private val meaningButtons: List<Button>
        get() = binding!!.let {
            listOf(it.studyMeaning0, it.studyMeaning1, it.studyMeaning2, it.studyMeaning3)
        }

    private fun defaultFactory(): ViewModelProvider.Factory {
        val container = (requireActivity().application as EnkiApplication).appContainer
        return EnkiViewModelFactory(
            container.studyRepository,
            container.settingsRepository,
            container.historyRepository,
            mode = mode(),
        )
    }

    /** Navigation argument selecting planned study or non-scoring extra practice. */
    private fun mode(): StudyMode = when (arguments?.getString(ARG_MODE)) {
        StudyMode.EXTRA.name -> StudyMode.EXTRA
        else -> StudyMode.PLANNED
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentStudyBinding.bind(view)
        this.binding = binding
        Helvetica.apply(binding.studyPrompt)
        Helvetica.apply(binding.studyAnswer)
        binding.studyAssessmentUnknown.setOnClickListener { viewModel.onSelfAssessed(SelfAssessment.UNKNOWN) }
        binding.studyAssessmentFuzzy.setOnClickListener { viewModel.onSelfAssessed(SelfAssessment.FUZZY) }
        binding.studyAssessmentKnown.setOnClickListener { viewModel.onSelfAssessed(SelfAssessment.KNOWN) }
        posButtons.forEach { button ->
            button.setOnClickListener { viewModel.onPartOfSpeechSelected(button.text.toString()) }
        }
        meaningButtons.forEach { button ->
            button.setOnClickListener { viewModel.onMeaningSelected(button.text.toString()) }
        }
        binding.studyContinue.setOnClickListener { viewModel.onContinue() }
        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    askBeforeLeaving()
                }
            },
        )
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.uiState.collect(::render)
        }
    }

    /** Back asks before abandoning the screen; the persisted session is kept either way. */
    private fun askBeforeLeaving() {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.study_exit_title)
            .setMessage(R.string.study_exit_message)
            .setPositiveButton(R.string.study_exit_keep) { _, _ -> }
            .setNegativeButton(R.string.study_exit_leave) { _, _ ->
                findNavController().popBackStack()
            }
            .show()
    }

    private fun navigateOnComplete() {
        if (mode() == StudyMode.EXTRA) {
            findNavController().popBackStack(R.id.homeFragment, false)
        } else {
            findNavController().navigate(
                R.id.completionFragment,
                null,
                NavOptions.Builder()
                    .setPopUpTo(R.id.studyFragment, inclusive = true)
                    .build(),
            )
        }
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    private fun render(state: StudyUiState) {
        val binding = binding ?: return
        when (state) {
            StudyUiState.Loading -> {
                binding.studyProgress.isVisible = false
                binding.studyPrompt.isVisible = false
                binding.studyComplete.isVisible = false
                binding.studyFeedbackGroup.isVisible = false
                binding.studyPosGroup.isVisible = false
                binding.studyMeaningGroup.isVisible = false
                binding.studyAssessmentRow.isVisible = false
                binding.studyContinue.isVisible = false
            }

            is StudyUiState.Prompt -> {
                binding.studyProgress.isVisible = true
                binding.studyProgress.text = state.progress
                binding.studyPrompt.isVisible = true
                binding.studyPrompt.text = state.prompt
                binding.studyComplete.isVisible = false
                binding.studyFeedbackGroup.isVisible = false
                binding.studyPosGroup.isVisible = false
                binding.studyMeaningGroup.isVisible = false
                binding.studyAssessmentRow.isVisible = true
                binding.studyContinue.isVisible = false
            }

            is StudyUiState.Quiz -> {
                binding.studyProgress.isVisible = true
                binding.studyPrompt.isVisible = true
                binding.studyPrompt.text = state.prompt
                binding.studyComplete.isVisible = false
                binding.studyFeedbackGroup.isVisible = false
                binding.studyPosGroup.isVisible = true
                state.partOfSpeechOptions.forEachIndexed { index, option ->
                    posButtons[index].text = option
                }
                markSelection(posButtons, state.selectedPartOfSpeech)
                binding.studyMeaningGroup.isVisible = true
                val unlocked = state.selectedPartOfSpeech != null
                meaningButtons.forEachIndexed { index, button ->
                    val option = state.meaningOptions[index]
                    button.text = option
                    button.contentDescription = option
                    button.isEnabled = unlocked
                    ViewCompat.setStateDescription(
                        button,
                        if (unlocked) null else getString(R.string.study_meaning_locked),
                    )
                }
                binding.studyAssessmentRow.isVisible = false
                binding.studyContinue.isVisible = false
            }

            is StudyUiState.Feedback -> {
                binding.studyProgress.isVisible = true
                binding.studyPrompt.isVisible = true
                binding.studyComplete.isVisible = false
                binding.studyFeedbackGroup.isVisible = true
                binding.studyAnswer.text = state.answer
                binding.studyPartOfSpeech.text = state.partOfSpeech
                binding.studyExamples.text = state.examples.joinToString("\n")
                binding.studyPosVerdict.text = verdict(R.string.study_part_of_speech, state.partOfSpeechCorrect)
                binding.studyMeaningVerdict.text = verdict(R.string.study_meaning, state.meaningCorrect)
                binding.studyPosGroup.isVisible = false
                binding.studyMeaningGroup.isVisible = false
                binding.studyAssessmentRow.isVisible = false
                binding.studyContinue.isVisible = true
            }
            StudyUiState.Complete -> {
                binding.studyProgress.isVisible = false
                binding.studyPrompt.isVisible = false
                binding.studyComplete.isVisible = true
                binding.studyFeedbackGroup.isVisible = false
                binding.studyPosGroup.isVisible = false
                binding.studyMeaningGroup.isVisible = false
                binding.studyAssessmentRow.isVisible = false
                binding.studyContinue.isVisible = false
                if (!navigatedOnComplete) {
                    navigatedOnComplete = true
                    navigateOnComplete()
                }
            }
        }
    }

    private fun markSelection(buttons: List<Button>, selected: String?) {
        buttons.forEach { button ->
            val isSelected = button.text.toString() == selected
            button.isSelected = isSelected
            button.setBackgroundResource(
                if (isSelected) R.drawable.button_selected else R.drawable.button_outline,
            )
            button.setTextColor(if (isSelected) Color.WHITE else Color.BLACK)
            // Black/white inversion stays the only visual channel; talk-back gets the words.
            ViewCompat.setStateDescription(
                button,
                if (isSelected) getString(R.string.study_state_selected) else null,
            )
        }
    }

    private fun verdict(labelRes: Int, correct: Boolean?): String = getString(
        R.string.study_verdict_format,
        getString(labelRes),
        getString(
            when (correct) {
                true -> R.string.study_verdict_correct
                false -> R.string.study_verdict_wrong
                null -> R.string.study_verdict_unanswered
            },
        ),
    )

    companion object {
        const val ARG_MODE = "mode"
    }
}
