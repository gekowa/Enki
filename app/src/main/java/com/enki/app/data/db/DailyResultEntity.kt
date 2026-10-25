package com.enki.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Settled score for one completed day. Thresholds are snapshotted at settlement time. */
@Entity(tableName = "daily_results", indices = [Index(value = ["localDate"], unique = true)])
data class DailyResultEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val localDate: String,
    val correctCount: Int,
    val plannedCount: Int,
    val percentage: Int,
    val stars: Int,
    val twoStarThreshold: Int,
    val threeStarThreshold: Int,
    val fourStarThreshold: Int,
    val fiveStarThreshold: Int,
    val createdAt: Long,
)
