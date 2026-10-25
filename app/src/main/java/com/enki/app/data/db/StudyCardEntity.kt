package com.enki.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.enki.app.data.Direction
import com.enki.app.scheduler.FsrsScheduler

/** One study direction of a word. Memory state is nullable until the first review. */
@Entity(
    tableName = "study_cards",
    indices = [Index(value = ["wordEntryId", "direction"], unique = true)],
    foreignKeys = [
        ForeignKey(
            entity = WordEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["wordEntryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class StudyCardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val wordEntryId: Long,
    val direction: Direction,
    val stability: Double? = null,
    val difficulty: Double? = null,
    val dueAt: Long = 0,
    val lastReviewAt: Long? = null,
    val repetitions: Int = 0,
    val lapses: Int = 0,
    val fsrsAlgorithmVersion: String,
    val fsrsParameterVersion: String,
) {
    companion object {
        fun new(wordEntryId: Long, direction: Direction) = StudyCardEntity(
            wordEntryId = wordEntryId,
            direction = direction,
            fsrsAlgorithmVersion = FsrsScheduler.ALGORITHM_VERSION,
            fsrsParameterVersion = FsrsScheduler.PARAMETER_VERSION,
        )
    }
}
