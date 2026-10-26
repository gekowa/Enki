package com.enki.app.ui.completion

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.enki.app.data.DailyResultRow
import com.enki.app.data.HistoryRepository
import com.enki.app.data.OpenSessionResult
import com.enki.app.data.StudyRepository
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CompletionUiState(
    val loading: Boolean = true,
    /** The just-settled immutable result; renders nothing until it arrives. */
    val result: DailyResultRow? = null,
    /** Due cards available for extra practice; 0 hides the 继续加练 button. */
    val extraCount: Int = 0,
)

sealed interface CompletionNavigation {
    data object ExtraStudy : CompletionNavigation
}

/**
 * Renders the settled day exactly as stored (never recomputes stars) and opens the
 * extra session. Extra practice never touches [com.enki.app.data.db.DailyResultEntity].
 */
class CompletionViewModel(
    private val studyRepository: StudyRepository,
    private val historyRepository: HistoryRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {
    private val _uiState = MutableStateFlow(CompletionUiState())
    val uiState: StateFlow<CompletionUiState> = _uiState.asStateFlow()

    private val _navigation = Channel<CompletionNavigation>(Channel.BUFFERED)
    val navigation: ReceiveChannel<CompletionNavigation> = _navigation

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.value = CompletionUiState(
                loading = false,
                result = historyRepository.latest(LocalDate.now(clock)),
                extraCount = studyRepository.dueCardCount(),
            )
        }
    }

    /** Opens (or re-opens) the extra session, then enters EXTRA study. */
    fun onExtraPracticeClicked() {
        if (_uiState.value.extraCount == 0) return
        viewModelScope.launch {
            when (studyRepository.openOrCreateExtraSession(LocalDate.now(clock))) {
                is OpenSessionResult.Opened -> _navigation.send(CompletionNavigation.ExtraStudy)
                OpenSessionResult.Empty -> Unit
            }
        }
    }
}
