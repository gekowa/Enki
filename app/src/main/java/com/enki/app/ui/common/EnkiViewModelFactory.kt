package com.enki.app.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.enki.app.data.StudyRepository
import com.enki.app.ui.study.StudyMode
import com.enki.app.ui.study.StudyViewModel
import java.time.Clock

/** Manual construction point; no dependency-injection framework in this app. */
class EnkiViewModelFactory(
    private val repository: StudyRepository,
    private val mode: StudyMode = StudyMode.PLANNED,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when (modelClass) {
        StudyViewModel::class.java -> StudyViewModel(repository, mode, clock) as T
        else -> throw IllegalArgumentException("Unsupported ViewModel: ${modelClass.name}")
    }
}
