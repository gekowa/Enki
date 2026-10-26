package com.enki.app.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.enki.app.data.HistoryRepository
import com.enki.app.data.StudyRepository
import com.enki.app.settings.SettingsRepository
import com.enki.app.ui.history.HistoryViewModel
import com.enki.app.ui.settings.SettingsViewModel
import com.enki.app.ui.study.StudyMode
import com.enki.app.ui.study.StudyViewModel
import java.time.Clock

/** Manual construction point; no dependency-injection framework in this app. */
class EnkiViewModelFactory(
    private val studyRepository: StudyRepository,
    private val settingsRepository: SettingsRepository,
    private val historyRepository: HistoryRepository,
    private val mode: StudyMode = StudyMode.PLANNED,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when (modelClass) {
        StudyViewModel::class.java -> StudyViewModel(studyRepository, mode, clock) as T
        SettingsViewModel::class.java -> SettingsViewModel(settingsRepository) as T
        HistoryViewModel::class.java -> HistoryViewModel(historyRepository, clock) as T
        else -> throw IllegalArgumentException("Unsupported ViewModel: ${modelClass.name}")
    }
}
