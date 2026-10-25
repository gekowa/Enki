package com.enki.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class SessionKind { PLANNED, EXTRA }

/** One day's session. Items are frozen at creation so later imports cannot mutate it. */
@Entity(tableName = "daily_sessions", indices = [Index(value = ["localDate", "kind"], unique = true)])
data class DailySessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val localDate: String,
    val kind: SessionKind,
    val createdAt: Long,
    val completedAt: Long? = null,
)
