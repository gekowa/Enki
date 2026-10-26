package com.enki.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update

/** Card, review-log, session, and session-item access. */
@Dao
interface StudyDao {
    @Insert
    suspend fun insertCards(cards: List<StudyCardEntity>)

    @Query("SELECT * FROM study_cards WHERE wordEntryId = :wordId ORDER BY direction")
    suspend fun cardsForWord(wordId: Long): List<StudyCardEntity>

    @Query("SELECT * FROM study_cards WHERE repetitions > 0 AND dueAt <= :now ORDER BY dueAt, id")
    suspend fun dueCards(now: Long): List<StudyCardEntity>

    @Query("SELECT * FROM study_cards WHERE repetitions = 0 ORDER BY id")
    suspend fun newCards(): List<StudyCardEntity>

    @Query("SELECT * FROM study_cards WHERE id = :id")
    suspend fun card(id: Long): StudyCardEntity

    @Query("UPDATE study_cards SET stability = :stability, difficulty = :difficulty, lastReviewAt = :reviewedAt WHERE id = :id")
    suspend fun setMemory(id: Long, stability: Double, difficulty: Double, reviewedAt: Long)

    @Update
    suspend fun updateCard(card: StudyCardEntity)

    @Insert
    suspend fun insertReview(log: ReviewLogEntity): Long

    @Query("SELECT * FROM review_logs WHERE cardId = :cardId ORDER BY id")
    suspend fun logsForCard(cardId: Long): List<ReviewLogEntity>

    @Insert
    suspend fun insertSession(session: DailySessionEntity): Long

    @Update
    suspend fun updateSession(session: DailySessionEntity)

    @Query("SELECT * FROM daily_sessions WHERE localDate = :localDate AND kind = :kind LIMIT 1")
    suspend fun sessionFor(localDate: String, kind: SessionKind): DailySessionEntity?

    @Query("SELECT * FROM daily_sessions WHERE id = :id")
    suspend fun session(id: Long): DailySessionEntity?

    @Query("UPDATE daily_sessions SET completedAt = :completedAt WHERE id = :id")
    suspend fun completeSession(id: Long, completedAt: Long)

    @Insert
    suspend fun insertItems(items: List<DailySessionItemEntity>)

    @Query("DELETE FROM daily_session_items WHERE sessionId = :sessionId")
    suspend fun deleteSessionItems(sessionId: Long)

    @Query("SELECT * FROM daily_session_items WHERE sessionId = :sessionId ORDER BY position")
    suspend fun itemsFor(sessionId: Long): List<DailySessionItemEntity>

    @Query("SELECT * FROM daily_session_items WHERE id = :id")
    suspend fun item(id: Long): DailySessionItemEntity

    @Query("SELECT * FROM daily_session_items WHERE sessionId = :sessionId AND completedAt IS NULL ORDER BY position LIMIT 1")
    suspend fun firstIncompleteItem(sessionId: Long): DailySessionItemEntity?

    @Query("SELECT COUNT(*) FROM daily_session_items WHERE sessionId = :sessionId AND completedAt IS NULL")
    suspend fun incompleteItemCount(sessionId: Long): Int

    @Update
    suspend fun updateItem(item: DailySessionItemEntity)
}
