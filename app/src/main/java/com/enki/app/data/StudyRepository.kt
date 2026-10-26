package com.enki.app.data

import androidx.room.withTransaction
import com.enki.app.data.db.DailySessionEntity
import com.enki.app.data.db.DailySessionItemEntity
import com.enki.app.data.db.EnkiDatabase
import com.enki.app.data.db.SessionKind
import com.enki.app.data.db.StudyCardEntity
import com.enki.app.study.CardCandidate
import com.enki.app.study.DailyPlanner
import com.enki.app.study.OptionBuilder
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

sealed interface OpenSessionResult {
    data class Opened(val sessionId: Long, val items: List<DailySessionItemEntity>) : OpenSessionResult
    data object Empty : OpenSessionResult
}

/** Opens or resumes a day's session. Items are frozen at creation so later imports cannot mutate them. */
class StudyRepository(
    private val database: EnkiDatabase,
    private val clock: Clock,
    private val planner: DailyPlanner = DailyPlanner(),
    private val optionBuilder: OptionBuilder = OptionBuilder(),
) {
    private val studyDao = database.studyDao()
    private val wordDao = database.wordDao()

    /** Same-day calls always return the existing planned session, completed or not. */
    suspend fun openOrCreateSession(
        localDate: LocalDate,
        target: Int,
        now: Instant = clock.instant(),
    ): OpenSessionResult = database.withTransaction {
        val dateKey = localDate.toString()
        studyDao.sessionFor(dateKey, SessionKind.PLANNED)?.let { existing ->
            return@withTransaction OpenSessionResult.Opened(existing.id, studyDao.itemsFor(existing.id))
        }
        val due = studyDao.dueCards(now.toEpochMilli()).map { it.candidate() }
        val fresh = studyDao.newCards().map { it.candidate() }
        val plan = planner.plan(due, fresh, target)
        if (plan.planned.isEmpty()) return@withTransaction OpenSessionResult.Empty
        val sessionId = studyDao.insertSession(
            DailySessionEntity(localDate = dateKey, kind = SessionKind.PLANNED, createdAt = now.toEpochMilli()),
        )
        insertSnapshot(sessionId, plan.planned, countsForScore = true)
        OpenSessionResult.Opened(sessionId, studyDao.itemsFor(sessionId))
    }

    /** Non-scoring practice over every currently due card; a finished extra session is re-snapshotted. */
    suspend fun openOrCreateExtraSession(
        localDate: LocalDate,
        now: Instant = clock.instant(),
    ): OpenSessionResult = database.withTransaction {
        val dateKey = localDate.toString()
        val existing = studyDao.sessionFor(dateKey, SessionKind.EXTRA)
        if (existing != null && existing.completedAt == null) {
            return@withTransaction OpenSessionResult.Opened(existing.id, studyDao.itemsFor(existing.id))
        }
        val dueCards = studyDao.dueCards(now.toEpochMilli())
        if (dueCards.isEmpty()) return@withTransaction OpenSessionResult.Empty
        val sessionId = if (existing == null) {
            studyDao.insertSession(
                DailySessionEntity(localDate = dateKey, kind = SessionKind.EXTRA, createdAt = now.toEpochMilli()),
            )
        } else {
            studyDao.updateSession(existing.copy(createdAt = now.toEpochMilli(), completedAt = null))
            existing.id
        }
        studyDao.deleteSessionItems(sessionId)
        insertSnapshot(sessionId, dueCards.map { it.candidate() }, countsForScore = false)
        OpenSessionResult.Opened(sessionId, studyDao.itemsFor(sessionId))
    }

    suspend fun currentItem(sessionId: Long): DailySessionItemEntity? = studyDao.firstIncompleteItem(sessionId)

    private suspend fun insertSnapshot(sessionId: Long, cards: List<CardCandidate>, countsForScore: Boolean) {
        studyDao.insertItems(
            cards.mapIndexed { position, candidate ->
                val card = studyDao.card(candidate.id)
                val word = wordDao.word(card.wordEntryId)
                    ?: error("card ${card.id} references missing word ${card.wordEntryId}")
                val (prompt, answer, distractors) = when (card.direction) {
                    Direction.SIDE_1_TO_SIDE_2 -> Triple(word.side1, word.side2, word.side2Distractors)
                    Direction.SIDE_2_TO_SIDE_1 -> Triple(word.side2, word.side1, word.side1Distractors)
                }
                DailySessionItemEntity(
                    sessionId = sessionId,
                    cardId = card.id,
                    position = position,
                    prompt = prompt,
                    answer = answer,
                    partOfSpeech = word.partOfSpeech,
                    example1 = word.examples[0],
                    example2 = word.examples[1],
                    example3 = word.examples[2],
                    partOfSpeechOptions = optionBuilder.partOfSpeechOptions(sessionId, card.id, word.partOfSpeech),
                    meaningOptions = optionBuilder.meaningOptions(sessionId, card.id, answer, distractors),
                    countsForScore = countsForScore,
                )
            },
        )
    }

    private fun StudyCardEntity.candidate() = CardCandidate(id, Instant.ofEpochMilli(dueAt))
}
