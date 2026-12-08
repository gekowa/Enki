package com.enki.app.ui.study

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.enki.app.data.OpenSessionResult
import com.enki.app.data.StudyRepository
import com.enki.app.data.SubmissionResult
import com.enki.app.data.db.DailySessionItemEntity
import com.enki.app.study.ReviewAnswer
import com.enki.app.settings.SettingsRepository
import com.enki.app.study.SelfAssessment
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class StudyMode { PLANNED, EXTRA }

sealed interface StudyUiState {
    data object Loading : StudyUiState
    data class Prompt(val itemId: Long, val prompt: String, val progress: String) : StudyUiState
    data class Quiz(
        val itemId: Long,
        val prompt: String,
        val assessment: SelfAssessment,
        val partOfSpeechOptions: List<String>,
        val meaningOptions: List<String>,
        val selectedPartOfSpeech: String?,
        val selectedMeaning: String?,
        val partOfSpeechRequired: Boolean,
    ) : StudyUiState
    data class Feedback(
        val answer: String,
        val partOfSpeech: String,
        val examples: List<String>,
        val partOfSpeechCorrect: Boolean?,
        val meaningCorrect: Boolean?,
        val partOfSpeechRequired: Boolean,
    ) : StudyUiState
    data object Complete : StudyUiState
}

/**
 * The only caller of [StudyRepository] on the study screen. The Fragment renders
 * [StudyUiState] and forwards clicks; it holds no scheduling or scoring logic.
 */
class StudyViewModel(
    private val repository: StudyRepository,
    private val mode: StudyMode = StudyMode.PLANNED,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val dailyTarget: () -> Int = { SettingsRepository.DEFAULT_DAILY_TARGET },
) : ViewModel() {

    private val _uiState = MutableStateFlow<StudyUiState>(StudyUiState.Loading)
    val uiState: StateFlow<StudyUiState> = _uiState.asStateFlow()

    private var sessionId: Long = 0
    private var totalItems: Int = 0
    private var current: DailySessionItemEntity? = null

    init {
        start()
    }

    /** Opens (or reloads after process death) today's frozen session for [mode]. */
    fun start() {
        _uiState.value = StudyUiState.Loading
        current = null
        viewModelScope.launch {
            val today = LocalDate.now(clock)
            val opened = when (mode) {
                StudyMode.PLANNED -> repository.openOrCreateSession(today, dailyTarget())
                StudyMode.EXTRA -> repository.openOrCreateExtraSession(today)
            }
            when (opened) {
                OpenSessionResult.Empty -> _uiState.value = StudyUiState.Complete
                is OpenSessionResult.Opened -> {
                    sessionId = opened.sessionId
                    totalItems = opened.items.size
                    loadCurrentItem()
                }
            }
        }
    }

    /** UNKNOWN skips the quiz; FUZZY/KNOWN enter the two-stage selection. */
    fun onSelfAssessed(assessment: SelfAssessment) {
        if (_uiState.value !is StudyUiState.Prompt) return
        val item = current ?: return
        if (assessment == SelfAssessment.UNKNOWN) {
            submit(
                ReviewAnswer(
                    assessment,
                    partOfSpeechCorrect = null,
                    meaningCorrect = null,
                    partOfSpeechRequired = item.partOfSpeech != "phrase",
                ),
            )
        } else {
            _uiState.value = StudyUiState.Quiz(
                itemId = item.id,
                prompt = item.prompt,
                assessment = assessment,
                partOfSpeechOptions = item.partOfSpeechOptions,
                meaningOptions = item.meaningOptions,
                selectedPartOfSpeech = null,
                selectedMeaning = null,
                partOfSpeechRequired = item.partOfSpeech != "phrase",
            )
        }
    }

    fun onPartOfSpeechSelected(option: String) {
        val state = _uiState.value as? StudyUiState.Quiz ?: return
        if (state.selectedPartOfSpeech == option) return
        updateSelection(state.copy(selectedPartOfSpeech = option))
    }

    fun onMeaningSelected(option: String) {
        val state = _uiState.value as? StudyUiState.Quiz ?: return
        if (state.selectedMeaning == option) return
        updateSelection(state.copy(selectedMeaning = option))
    }

    /** Records either first choice; submits once all required choices are present. */
    private fun updateSelection(state: StudyUiState.Quiz) {
        val selectedPartOfSpeech = state.selectedPartOfSpeech
        val selectedMeaning = state.selectedMeaning
        if ((state.partOfSpeechRequired && selectedPartOfSpeech == null) || selectedMeaning == null) {
            _uiState.value = state
            return
        }
        val item = current ?: return
        submit(
            ReviewAnswer(
                assessment = state.assessment,
                partOfSpeechCorrect = if (state.partOfSpeechRequired) {
                    selectedPartOfSpeech == item.partOfSpeech
                } else {
                    null
                },
                meaningCorrect = selectedMeaning == item.answer,
                partOfSpeechRequired = state.partOfSpeechRequired,
            ),
        )
    }

    fun onContinue() {
        if (_uiState.value !is StudyUiState.Feedback) return
        _uiState.value = StudyUiState.Loading
        viewModelScope.launch { loadCurrentItem() }
    }

    private fun submit(answer: ReviewAnswer) {
        val item = current ?: return
        // Leaving Quiz locks double submissions: further taps no-op in the guards above.
        _uiState.value = StudyUiState.Loading
        viewModelScope.launch {
            val result = when (mode) {
                StudyMode.PLANNED -> repository.submitFirstAttempt(item.id, answer)
                StudyMode.EXTRA -> repository.submitExtraAnswer(item.id, answer)
            }
            when (result) {
                is SubmissionResult.Feedback -> _uiState.value = StudyUiState.Feedback(
                    answer = result.answer,
                    partOfSpeech = result.partOfSpeech,
                    examples = result.examples,
                    partOfSpeechCorrect = result.partOfSpeechCorrect,
                    meaningCorrect = result.meaningCorrect,
                    partOfSpeechRequired = answer.partOfSpeechRequired,
                )
                // A raced duplicate submit already answered this item; reload the true position.
                SubmissionResult.AlreadyCompleted -> loadCurrentItem()
            }
        }
    }

    private suspend fun loadCurrentItem() {
        val item = repository.currentItem(sessionId)
        current = item
        _uiState.value = if (item == null) {
            StudyUiState.Complete
        } else {
            StudyUiState.Prompt(item.id, item.prompt, "${item.position + 1}/$totalItems")
        }
    }

}
