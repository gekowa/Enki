package com.enki.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.enki.app.scheduler.FsrsRating

/** Immutable record of one completed review of one card. */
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
    val reviewedAt: Long,
    val stability: Double,
    val difficulty: Double,
    val scheduledIntervalDays: Int,
)
