package com.enki.app

import android.content.Context
import androidx.room.Room
import com.enki.app.data.HistoryRepository
import com.enki.app.data.StudyRepository
import com.enki.app.data.db.EnkiDatabase
import com.enki.app.settings.SettingsRepository
import java.time.Clock

/** Single place where later tasks wire app-wide dependencies. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: EnkiDatabase by lazy {
        Room.databaseBuilder(appContext, EnkiDatabase::class.java, DATABASE_NAME).build()
    }

    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }

    val studyRepository: StudyRepository by lazy {
        StudyRepository(database, Clock.systemDefaultZone(), settings = settingsRepository)
    }

    val historyRepository: HistoryRepository by lazy { HistoryRepository(database) }

    private companion object {
        const val DATABASE_NAME = "enki.db"
    }
}
