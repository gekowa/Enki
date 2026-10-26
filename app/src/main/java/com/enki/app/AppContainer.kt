package com.enki.app

import android.content.Context
import androidx.room.Room
import com.enki.app.data.HistoryRepository
import com.enki.app.data.StudyRepository
import com.enki.app.data.WordRepository
import com.enki.app.data.db.EnkiDatabase
import com.enki.app.importing.CsvImporter
import com.enki.app.scheduler.FsrsScheduler
import com.enki.app.settings.SettingsRepository
import java.time.Clock

/** Single place where app-wide dependencies are constructed; no DI framework. */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    val database: EnkiDatabase by lazy {
        Room.databaseBuilder(appContext, EnkiDatabase::class.java, DATABASE_NAME).build()
    }

    val scheduler: FsrsScheduler by lazy { FsrsScheduler() }

    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }

    val wordRepository: WordRepository by lazy { WordRepository(database) }

    val studyRepository: StudyRepository by lazy {
        StudyRepository(
            database,
            Clock.systemDefaultZone(),
            scheduler = scheduler,
            settings = settingsRepository,
        )
    }

    val historyRepository: HistoryRepository by lazy { HistoryRepository(database) }

    val csvImporter: CsvImporter by lazy { CsvImporter(wordRepository, appContext.cacheDir) }

    private companion object {
        const val DATABASE_NAME = "enki.db"
    }
}
