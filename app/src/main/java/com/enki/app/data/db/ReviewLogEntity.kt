package com.enki.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.enki.app.scheduler.FsrsRating
import com.enki.app.study.SelfAssessment

/** Immutable record of one completed review of one card (spec §10.3). */
@Entity(
    tableName = "review_logs",
    indices = [Index("cardId")],
    foreignKeys = [
        ForeignKey(
            entity = StudyCardEntity::class,
            parentColumns = ["id"],
            childColumns = ["cardId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class ReviewLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cardId: Long,
    val sessionId: Long?,
    val rating: FsrsRating,
    /** 用户自评; with [SelfAssessment.UNKNOWN] both correctness flags are null. */
    val selfAssessment: SelfAssessment,
    /** 词性是否正确; null when the user answered UNKNOWN. */
    val partOfSpeechCorrect: Boolean?,
    /** 释义是否正确; null when the user answered UNKNOWN. */
    val meaningCorrect: Boolean?,
    val reviewedAt: Long,
    /** FSRS state before the review; null stability/difficulty means first review. */
    val preStability: Double?,
    val preDifficulty: Double?,
    val preDueAt: Long,
    /** FSRS state after the review. */
    val stability: Double,
    val difficulty: Double,
    val dueAt: Long,
    val scheduledIntervalDays: Int,
)
