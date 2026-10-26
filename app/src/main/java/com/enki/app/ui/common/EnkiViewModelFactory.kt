package com.enki.app.ui.common

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.enki.app.data.HistoryRepository
import com.enki.app.data.StudyRepository
import com.enki.app.importing.CsvImporter
import com.enki.app.settings.SettingsRepository
import com.enki.app.ui.completion.CompletionViewModel
import com.enki.app.ui.history.HistoryViewModel
import com.enki.app.ui.home.HomeViewModel
import com.enki.app.ui.importing.ImportViewModel
import com.enki.app.ui.settings.SettingsViewModel
import com.enki.app.ui.study.StudyMode
import com.enki.app.ui.study.StudyViewModel
import java.time.Clock

/** Manual construction point; no dependency-injection framework in this app. */
class EnkiViewModelFactory(
    private val studyRepository: StudyRepository,
    private val settingsRepository: SettingsRepository,
    private val historyRepository: HistoryRepository,
    private val csvImporter: CsvImporter? = null,
    private val permissionChecker: (() -> Boolean)? = null,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
    private val mode: StudyMode = StudyMode.PLANNED,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when (modelClass) {
        StudyViewModel::class.java ->
            StudyViewModel(studyRepository, mode, clock) { settingsRepository.dailyTarget() } as T
        SettingsViewModel::class.java -> SettingsViewModel(settingsRepository) as T
        HistoryViewModel::class.java -> HistoryViewModel(historyRepository, clock) as T
        HomeViewModel::class.java -> HomeViewModel(studyRepository, settingsRepository, historyRepository, clock) as T
        CompletionViewModel::class.java -> CompletionViewModel(studyRepository, historyRepository, clock) as T
        ImportViewModel::class.java -> ImportViewModel(
            importer = csvImporter ?: missing("csvImporter"),
            hasPermission = permissionChecker ?: missing("permissionChecker"),
            sdkInt = sdkInt,
        ) as T
        else -> throw IllegalArgumentException("Unsupported ViewModel: ${modelClass.name}")
    }

    private fun missing(name: String): Nothing =
        throw IllegalArgumentException("EnkiViewModelFactory requires $name for this ViewModel")
}
