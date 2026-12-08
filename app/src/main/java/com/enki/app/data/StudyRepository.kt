package com.enki.app.data

import androidx.room.withTransaction
import com.enki.app.data.db.DailyResultEntity
import com.enki.app.data.db.DailySessionEntity
import com.enki.app.data.db.DailySessionItemEntity
import com.enki.app.data.db.EnkiDatabase
import com.enki.app.data.db.SessionKind
import com.enki.app.data.db.StudyCardEntity
import com.enki.app.data.db.StudyDao
import com.enki.app.data.db.ReviewLogEntity
import com.enki.app.scheduler.FsrsCardState
import com.enki.app.scheduler.FsrsRating
import com.enki.app.scheduler.FsrsScheduler
import com.enki.app.scheduler.MemoryState
import com.enki.app.settings.SettingsRepository
import com.enki.app.study.CardCandidate
import com.enki.app.study.DailyPlanner
import com.enki.app.study.OptionBuilder
import com.enki.app.study.ReviewAnswer
import com.enki.app.study.ScoreCalculator
import com.enki.app.study.SessionCardOrder
import com.enki.app.study.toDecision
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

/** What today's plan would be if created now; Home renders it without creating anything. */
data class HomePreview(
    val plannedCount: Int,
    val dueCount: Int,
    val newCount: Int,
    val extraDueCount: Int,
)

/** Frozen progress of an existing session: the total it was created with and what is left. */
data class SessionProgress(val total: Int, val remaining: Int)

sealed interface OpenSessionResult {
    data class Opened(val sessionId: Long, val items: List<DailySessionItemEntity>) : OpenSessionResult
    data object Empty : OpenSessionResult
}

sealed interface SubmissionResult {
    data class Feedback(
        val answer: String,
        val partOfSpeech: String,
        val examples: List<String>,
        val partOfSpeechCorrect: Boolean?,
        val meaningCorrect: Boolean?,
    ) : SubmissionResult

    /** The item was already answered; nothing was rescheduled, logged, or rescored. */
    data object AlreadyCompleted : SubmissionResult
}

/** Opens or resumes a day's session. Items are frozen at creation so later imports cannot mutate them. */
class StudyRepository(
    private val database: EnkiDatabase,
    private val clock: Clock,
    private val planner: DailyPlanner = DailyPlanner(),
    private val optionBuilder: OptionBuilder = OptionBuilder(),
    private val scheduler: FsrsScheduler = FsrsScheduler(),
    private val settings: SettingsRepository,
    private val studyDao: StudyDao = database.studyDao(),
    private val sessionCardOrder: SessionCardOrder = SessionCardOrder(),
) {
    private val wordDao = database.wordDao()
    private val historyDao = database.historyDao()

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

    /** Live Home preview: what today's plan would be, without creating a session. */
    suspend fun homePreview(target: Int, now: Instant = clock.instant()): HomePreview {
        val due = studyDao.dueCards(now.toEpochMilli()).map { it.candidate() }
        val fresh = studyDao.newCards().map { it.candidate() }
        val plan = planner.plan(due, fresh, target)
        return HomePreview(
            plannedCount = plan.planned.size,
            dueCount = due.size,
            newCount = fresh.size,
            extraDueCount = plan.extraDue.size,
        )
    }

    /** Frozen progress of today's PLANNED session: total items and unanswered ones. */
    suspend fun plannedSessionProgress(localDate: LocalDate): SessionProgress? {
        val session = studyDao.sessionFor(localDate.toString(), SessionKind.PLANNED) ?: return null
        return SessionProgress(
            total = studyDao.itemsFor(session.id).size,
            remaining = studyDao.incompleteItemCount(session.id),
        )
    }

    /** Cards currently due: the extra-practice pool behind the completion screen's suggestion. */
    suspend fun dueCardCount(now: Instant = clock.instant()): Int = studyDao.dueCards(now.toEpochMilli()).size

    suspend fun currentItem(sessionId: Long): DailySessionItemEntity? = studyDao.firstIncompleteItem(sessionId)

    /** Scores a planned item's frozen first attempt. Exactly once: duplicates change nothing. */
    suspend fun submitFirstAttempt(
        itemId: Long,
        answer: ReviewAnswer,
        reviewedAt: Instant = clock.instant(),
    ): SubmissionResult = submitAnswer(itemId, answer, reviewedAt, countsForScore = true)

    /** Extra practice: reschedules FSRS and logs the review, but never scores or settles the day. */
    suspend fun submitExtraAnswer(
        itemId: Long,
        answer: ReviewAnswer,
        reviewedAt: Instant = clock.instant(),
    ): SubmissionResult = submitAnswer(itemId, answer, reviewedAt, countsForScore = false)

    private suspend fun submitAnswer(
        itemId: Long,
        answer: ReviewAnswer,
        reviewedAt: Instant,
        countsForScore: Boolean,
    ): SubmissionResult = database.withTransaction {
        val item = studyDao.item(itemId)
        require(item.countsForScore == countsForScore) {
            "item $itemId countsForScore=${item.countsForScore}; use the matching submit method"
        }
        if (item.completedAt != null) return@withTransaction SubmissionResult.AlreadyCompleted

        val decision = answer.toDecision()
        val card = studyDao.card(item.cardId)
        val scheduled = scheduler.schedule(card.priorState(), decision.rating, reviewedAt)
        studyDao.updateCard(
            card.copy(
                stability = scheduled.state.stability,
                difficulty = scheduled.state.difficulty,
                dueAt = scheduled.dueAt.toEpochMilli(),
                lastReviewAt = reviewedAt.toEpochMilli(),
                repetitions = card.repetitions + 1,
                lapses = card.lapses + if (decision.rating == FsrsRating.AGAIN) 1 else 0,
            ),
        )
        studyDao.insertReview(
            ReviewLogEntity(
                cardId = card.id,
                sessionId = item.sessionId,
                rating = decision.rating,
                selfAssessment = answer.assessment,
                partOfSpeechCorrect = answer.partOfSpeechCorrect,
                meaningCorrect = answer.meaningCorrect,
                reviewedAt = reviewedAt.toEpochMilli(),
                preStability = card.stability,
                preDifficulty = card.difficulty,
                preDueAt = card.dueAt,
                stability = scheduled.state.stability,
                difficulty = scheduled.state.difficulty,
                dueAt = scheduled.dueAt.toEpochMilli(),
                scheduledIntervalDays = scheduled.intervalDays,
            ),
        )
        studyDao.updateItem(
            item.copy(
                completedAt = reviewedAt.toEpochMilli(),
                firstScore = if (countsForScore) decision.firstScore else null,
            ),
        )
        if (studyDao.incompleteItemCount(item.sessionId) == 0) {
            studyDao.completeSession(item.sessionId, reviewedAt.toEpochMilli())
            if (countsForScore) {
                settleCompletedSession(item.sessionId, reviewedAt.toEpochMilli())
            }
        }
        SubmissionResult.Feedback(
            answer = item.answer,
            partOfSpeech = item.partOfSpeech,
            examples = listOf(item.example1, item.example2, item.example3),
            partOfSpeechCorrect = answer.partOfSpeechCorrect,
            meaningCorrect = answer.meaningCorrect,
        )
    }

    /**
     * Runs inside the submit transaction once the last planned item completes. Settlement reads a
     * snapshot of the current thresholds, is keyed by the session's frozen local date (immune to
     * later clock/zone changes), and is idempotent: an existing result is returned untouched, and
     * the unique local-date index (INSERT ABORT) backs that guarantee.
     */
    private suspend fun settleCompletedSession(sessionId: Long, createdAt: Long): DailyResultEntity {
        val session = studyDao.session(sessionId) ?: error("session $sessionId vanished mid-transaction")
        historyDao.byDate(session.localDate)?.let { return it }
        val items = studyDao.itemsFor(sessionId)
        val correct = items.count { it.firstScore == 1 }
        val thresholds = settings.thresholds()
        val calculator = ScoreCalculator(thresholds)
        val percentage = calculator.percentage(correct, items.size)
        historyDao.insert(
            DailyResultEntity(
                localDate = session.localDate,
                correctCount = correct,
                plannedCount = items.size,
                percentage = percentage,
                stars = calculator.stars(percentage),
                twoStarThreshold = thresholds.two,
                threeStarThreshold = thresholds.three,
                fourStarThreshold = thresholds.four,
                fiveStarThreshold = thresholds.five,
                createdAt = createdAt,
            ),
        )
        return historyDao.byDate(session.localDate) ?: error("settled result for ${session.localDate} vanished")
    }

    private fun StudyCardEntity.priorState(): FsrsCardState? {
        val stability = stability ?: return null
        val difficulty = difficulty ?: return null
        val lastReview = lastReviewAt ?: return null
        return FsrsCardState(MemoryState(stability, difficulty), Instant.ofEpochMilli(lastReview))
    }

    private suspend fun insertSnapshot(sessionId: Long, cards: List<CardCandidate>, countsForScore: Boolean) {
        studyDao.insertItems(
            sessionCardOrder.order(cards).mapIndexed { position, candidate ->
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

    private fun StudyCardEntity.candidate() = CardCandidate(id, wordEntryId, Instant.ofEpochMilli(dueAt))
}
