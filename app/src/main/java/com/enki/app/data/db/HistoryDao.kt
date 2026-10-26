package com.enki.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/** Immutable daily results. ABORT keeps exactly one row per local date. */
@Dao
interface HistoryDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(result: DailyResultEntity): Long

    @Query("SELECT * FROM daily_results WHERE localDate = :localDate")
    suspend fun byDate(localDate: String): DailyResultEntity?

    @Query("SELECT * FROM daily_results WHERE localDate BETWEEN :from AND :to ORDER BY localDate")
    suspend fun betweenDates(from: String, to: String): List<DailyResultEntity>

    /** PLANNED days with no settled result: the only source of 未完成 history rows. */
    @Query(
        "SELECT daily_sessions.* FROM daily_sessions " +
            "WHERE kind = 'PLANNED' AND localDate BETWEEN :from AND :to " +
            "AND localDate NOT IN (SELECT localDate FROM daily_results) " +
            "ORDER BY localDate",
    )
    suspend fun incompletePlannedSessions(from: String, to: String): List<DailySessionEntity>
}
