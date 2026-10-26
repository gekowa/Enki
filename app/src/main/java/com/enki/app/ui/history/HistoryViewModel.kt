package com.enki.app.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.enki.app.data.DailyResultRow
import com.enki.app.data.HistoryRepository
import com.enki.app.data.SevenDaySummary
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HistoryUiState(
    val yearMonth: YearMonth,
    val rows: List<DailyResultRow> = emptyList(),
    val summary: SevenDaySummary = SevenDaySummary(averagePercentage = 0, completedDays = 0),
)

/** The only caller of [HistoryRepository] on the history screen. */
class HistoryViewModel(
    private val history: HistoryRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {
    private val _uiState = MutableStateFlow(HistoryUiState(yearMonth = YearMonth.from(LocalDate.now(clock))))
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        val today = LocalDate.now(clock)
        viewModelScope.launch {
            _uiState.value = HistoryUiState(
                yearMonth = YearMonth.from(today),
                rows = history.month(YearMonth.from(today)),
                summary = history.recentSevenDays(today),
            )
        }
    }
}
