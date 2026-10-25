package com.enki.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import org.json.JSONArray

@Database(
    entities = [
        WordEntryEntity::class,
        StudyCardEntity::class,
        ReviewLogEntity::class,
        DailySessionEntity::class,
        DailySessionItemEntity::class,
        DailyResultEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(EnkiDatabase.Converters::class)
abstract class EnkiDatabase : RoomDatabase() {
    abstract fun wordDao(): WordDao

    abstract fun studyDao(): StudyDao

    abstract fun historyDao(): HistoryDao

    /** JSON encoding keeps empty strings and embedded separators unambiguous. */
    class Converters {
        @TypeConverter
        fun encode(values: List<String>): String = JSONArray(values).toString()

        @TypeConverter
        fun decode(value: String): List<String> {
            val array = JSONArray(value)
            return List(array.length()) { array.getString(it) }
        }
    }

    companion object {
        /** Test-only factory; the app builds its persisted instance in AppContainer. */
        fun inMemory(context: Context): EnkiDatabase =
            Room.inMemoryDatabaseBuilder(context, EnkiDatabase::class.java)
                .allowMainThreadQueries()
                .build()
    }
}
