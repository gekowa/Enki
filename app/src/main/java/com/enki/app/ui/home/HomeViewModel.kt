package com.enki.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.enki.app.data.HistoryRepository
import com.enki.app.data.SevenDaySummary
import com.enki.app.data.StudyRepository
import com.enki.app.settings.SettingsRepository
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HomeUiState(
    val loading: Boolean = true,
    val target: Int = 0,
    val plannedCount: Int = 0,
    val dueCount: Int = 0,
    val newCount: Int = 0,
    val extraDueCount: Int = 0,
    /** A frozen session with unanswered items exists; the button says 继续学习. */
    val resumed: Boolean = false,
    /** Today's planned session exists and is fully answered (already settled). */
    val dayCompleted: Boolean = false,
    val summary: SevenDaySummary = SevenDaySummary(averagePercentage = 0, completedDays = 0),
)

/** Where the single Start/Resume button leads. */
sealed interface HomeNavigation {
    data object Study : HomeNavigation
}

/**
 * The only reader of the plan preview on the Home screen. It never creates a
 * session; [com.enki.app.ui.study.StudyViewModel] owns session creation.
 */
class HomeViewModel(
    private val studyRepository: StudyRepository,
    private val settingsRepository: SettingsRepository,
    private val historyRepository: HistoryRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {
    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _navigation = Channel<HomeNavigation>(Channel.BUFFERED)
    val navigation: ReceiveChannel<HomeNavigation> = _navigation

    init {
        refresh()
    }

    /** Re-reads everything; also called on every resume so returning from study refreshes. */
    fun refresh() {
        viewModelScope.launch {
            val today = LocalDate.now(clock)
            val target = settingsRepository.dailyTarget()
            val preview = studyRepository.homePreview(target)
            val progress = studyRepository.plannedSessionProgress(today)
            _uiState.value = HomeUiState(
                loading = false,
                target = target,
                plannedCount = progress?.total ?: preview.plannedCount,
                dueCount = preview.dueCount,
                newCount = preview.newCount,
                extraDueCount = preview.extraDueCount,
                resumed = progress != null && progress.remaining > 0,
                dayCompleted = progress != null && progress.remaining == 0,
                summary = historyRepository.recentSevenDays(today),
            )
        }
    }

    /** Emits only when there is something to open: an unfinished frozen session or a live plan. */
    fun onStartClicked() {
        val state = _uiState.value
        if (!state.dayCompleted && (state.resumed || state.plannedCount > 0)) {
            viewModelScope.launch { _navigation.send(HomeNavigation.Study) }
        }
    }
}
