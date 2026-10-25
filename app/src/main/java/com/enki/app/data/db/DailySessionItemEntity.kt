package com.enki.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Frozen snapshot of one card inside one session; survives source-word edits and reimports. */
@Entity(
    tableName = "daily_session_items",
    indices = [Index(value = ["sessionId", "position"], unique = true), Index("cardId")],
    foreignKeys = [
        ForeignKey(
            entity = DailySessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class DailySessionItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val cardId: Long,
    val position: Int,
    val prompt: String,
    val answer: String,
    val partOfSpeech: String,
    val example1: String,
    val example2: String,
    val example3: String,
    val partOfSpeechOptions: List<String>,
    val meaningOptions: List<String>,
    val countsForScore: Boolean,
    val completedAt: Long? = null,
    val firstScore: Int? = null,
)
