package com.enki.app.data

import androidx.test.core.app.ApplicationProvider
import com.enki.app.data.db.EnkiDatabase
import com.enki.app.data.db.ReviewLogEntity
import com.enki.app.data.db.SessionKind
import com.enki.app.data.db.StudyDao
import com.enki.app.data.db.WordDao
import com.enki.app.scheduler.FsrsCardState
import com.enki.app.scheduler.FsrsRating
import com.enki.app.scheduler.FsrsScheduler
import com.enki.app.scheduler.MemoryState
import com.enki.app.settings.SettingsRepository
import com.enki.app.study.OptionBuilder
import com.enki.app.study.ReviewAnswer
import com.enki.app.study.SelfAssessment
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Robolectric 4.16 supports up to SDK 36; app targets 37
class StudyRepositoryTest {
    private lateinit var database: EnkiDatabase
    private lateinit var wordDao: WordDao
    private lateinit var studyDao: StudyDao
    private lateinit var wordRepository: WordRepository
    private lateinit var settings: SettingsRepository
    private lateinit var repository: StudyRepository
    private val now = Instant.ofEpochMilli(1_769_472_000_000L)
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val today = LocalDate.of(2026, 10, 26)
    private val tomorrow = LocalDate.of(2026, 10, 27)
    private val optionBuilder = OptionBuilder()
    private val scheduler = FsrsScheduler()
    private val priorReviewAt = now.minus(java.time.Duration.ofDays(2))

    @Before fun setUp() {
        database = EnkiDatabase.inMemory(ApplicationProvider.getApplicationContext())
        wordDao = database.wordDao()
        studyDao = database.studyDao()
        wordRepository = WordRepository(database)
        settings = SettingsRepository(ApplicationProvider.getApplicationContext())
        repository = StudyRepository(database, clock, settings = settings)
    }

    @After fun tearDown() {
        database.close()
    }

    @Test fun extraSessionSeparatesSingleDueCardFromPairedWord() = runTest {
        importWords(2)
        makeDue(card(wordId = 1, Direction.SIDE_1_TO_SIDE_2).id)
        makeDue(card(wordId = 2, Direction.SIDE_1_TO_SIDE_2).id)
        makeDue(card(wordId = 2, Direction.SIDE_2_TO_SIDE_1).id)

        val extra = repository.openOrCreateExtraSession(today, now = now) as OpenSessionResult.Opened

        assertThat(extra.items.map { studyDao.card(it.cardId).wordEntryId })
            .containsExactly(2L, 1L, 2L)
            .inOrder()
    }

    @Test fun plannedAndExtraSessionsSeparateSameWordDirections() = runTest {
        importWords(3)

        val planned = repository.openOrCreateSession(today, target = 6, now = now) as OpenSessionResult.Opened
        assertThat(planned.items.map { studyDao.card(it.cardId).wordEntryId })
            .containsExactly(1L, 2L, 3L, 1L, 2L, 3L)
            .inOrder()

        val resumed = repository.openOrCreateSession(today, target = 6, now = now) as OpenSessionResult.Opened
        assertThat(resumed.items).isEqualTo(planned.items)

        (1L..3L).flatMap { studyDao.cardsForWord(it) }.forEach { makeDue(it.id) }
        val extra = repository.openOrCreateExtraSession(today, now = now) as OpenSessionResult.Opened
        assertThat(extra.items.map { studyDao.card(it.cardId).wordEntryId })
            .containsExactly(1L, 2L, 3L, 1L, 2L, 3L)
            .inOrder()
    }

    @Test fun plansDueFirstThenFreshWithFrozenOptions() = runTest {
        importWords(2)
        val dueCard = card(wordId = 1, Direction.SIDE_1_TO_SIDE_2)
        makeDue(dueCard.id)

        val result = repository.openOrCreateSession(today, target = 2, now = now)

        val items = (result as OpenSessionResult.Opened).items
        // Cards are created per word in direction order, so fresh fill takes the reverse card of word 1.
        assertThat(items.map { it.cardId }).containsExactly(dueCard.id, card(wordId = 1, Direction.SIDE_2_TO_SIDE_1).id).inOrder()
        assertThat(items.map { it.countsForScore }).containsExactly(true, true)

        val forward = items.first()
        assertThat(forward.prompt).isEqualTo("side1-1")
        assertThat(forward.answer).isEqualTo("side2-1")
        assertThat(forward.partOfSpeech).isEqualTo("n.")
        assertThat(forward.example1).isEqualTo("example1-1")
        assertThat(forward.example2).isEqualTo("example2-1")
        assertThat(forward.example3).isEqualTo("example3-1")
        assertThat(forward.partOfSpeechOptions)
            .isEqualTo(optionBuilder.partOfSpeechOptions(result.sessionId, forward.cardId, "n."))
        assertThat(forward.meaningOptions)
            .isEqualTo(optionBuilder.meaningOptions(result.sessionId, forward.cardId, "side2-1", listOf("s2b-1", "s2c-1", "s2d-1")))

        val reverse = items.last()
        assertThat(reverse.prompt).isEqualTo("side2-1")
        assertThat(reverse.answer).isEqualTo("side1-1")
        assertThat(reverse.meaningOptions)
            .isEqualTo(optionBuilder.meaningOptions(result.sessionId, reverse.cardId, "side1-1", listOf("s1b-1", "s1c-1", "s1d-1")))

        assertThat(repository.currentItem(result.sessionId)).isEqualTo(forward)
    }

    @Test fun dueOverflowStaysOutOfPlannedSession() = runTest {
        importWords(3)
        val overflow = card(wordId = 3, Direction.SIDE_1_TO_SIDE_2)
        listOf(1L, 2L, 3L).forEach { wordId -> makeDue(card(wordId, Direction.SIDE_1_TO_SIDE_2).id) }

        val result = repository.openOrCreateSession(today, target = 2, now = now)

        val items = (result as OpenSessionResult.Opened).items
        assertThat(items).hasSize(2)
        assertThat(items.map { it.cardId }).doesNotContain(overflow.id)
    }

    @Test fun emptyLibraryReturnsEmptyWithoutInsertingSession() = runTest {
        assertThat(repository.openOrCreateSession(today, target = 10, now = now)).isEqualTo(OpenSessionResult.Empty)
        assertThat(repository.openOrCreateExtraSession(today, now = now)).isEqualTo(OpenSessionResult.Empty)
        assertThat(studyDao.sessionFor(today.toString(), SessionKind.PLANNED)).isNull()
        assertThat(studyDao.sessionFor(today.toString(), SessionKind.EXTRA)).isNull()
    }

    @Test fun resumeAfterWordUpdateKeepsOriginalSnapshot() = runTest {
        importWords(1)
        val original = (repository.openOrCreateSession(today, target = 2, now = now) as OpenSessionResult.Opened)

        wordRepository.upsert(
            listOf(
                sampleWord(
                    index = 1,
                    examples = listOf("changed1", "changed2", "changed3"),
                    side1Distractors = listOf("nb", "nc", "nd"),
                    side2Distractors = listOf("xb", "xc", "xd"),
                ),
            ),
        )

        val resumed = repository.openOrCreateSession(today, target = 2, now = now) as OpenSessionResult.Opened
        assertThat(resumed.sessionId).isEqualTo(original.sessionId)
        assertThat(resumed.items).isEqualTo(original.items)
        assertThat(resumed.items.first().example1).isEqualTo("example1-1")

        val nextDay = repository.openOrCreateSession(tomorrow, target = 2, now = now) as OpenSessionResult.Opened
        assertThat(nextDay.sessionId).isNotEqualTo(original.sessionId)
        assertThat(nextDay.items.first().example1).isEqualTo("changed1")
        assertThat(nextDay.items.first().meaningOptions).containsExactly("side2-1", "xb", "xc", "xd")
    }

    @Test fun completedPlanResumesSameDayAndExtraPracticeDoesNotScore() = runTest {
        importWords(2)
        val planned = (repository.openOrCreateSession(today, target = 2, now = now) as OpenSessionResult.Opened)
        studyDao.completeSession(planned.sessionId, now.toEpochMilli())

        val reopened = repository.openOrCreateSession(today, target = 2, now = now) as OpenSessionResult.Opened
        assertThat(reopened.sessionId).isEqualTo(planned.sessionId)
        assertThat(reopened.items).isEqualTo(planned.items)

        val failedAgain = card(wordId = 2, Direction.SIDE_1_TO_SIDE_2)
        makeDue(failedAgain.id)
        val extra = repository.openOrCreateExtraSession(today, now = now) as OpenSessionResult.Opened
        assertThat(extra.items.map { it.cardId }).containsExactly(failedAgain.id)
        assertThat(extra.items.map { it.countsForScore }).containsExactly(false)
        assertThat(planned.items.map { it.cardId }).doesNotContain(failedAgain.id)
        assertThat(extra.sessionId).isNotEqualTo(planned.sessionId)
    }

    @Test fun extraSessionResumesThenIsReplacedOnceCompleted() = runTest {
        importWords(3)
        makeDue(card(wordId = 1, Direction.SIDE_1_TO_SIDE_2).id)
        makeDue(card(wordId = 2, Direction.SIDE_1_TO_SIDE_2).id)

        val first = repository.openOrCreateExtraSession(today, now = now) as OpenSessionResult.Opened
        val firstCards = first.items.map { it.cardId }
        assertThat(firstCards).hasSize(2)

        val resumed = repository.openOrCreateExtraSession(today, now = now) as OpenSessionResult.Opened
        assertThat(resumed.sessionId).isEqualTo(first.sessionId)
        assertThat(resumed.items).isEqualTo(first.items)

        studyDao.completeSession(first.sessionId, now.toEpochMilli())
        makeDue(card(wordId = 3, Direction.SIDE_1_TO_SIDE_2).id)

        val replaced = repository.openOrCreateExtraSession(today, now = now) as OpenSessionResult.Opened
        assertThat(replaced.sessionId).isEqualTo(first.sessionId)
        assertThat(replaced.items.map { it.cardId })
            .containsExactly(firstCards[0], firstCards[1], card(wordId = 3, Direction.SIDE_1_TO_SIDE_2).id).inOrder()

        assertThat(replaced.items.map { it.countsForScore }).containsExactly(false, false, false)
    }

    @Test fun drainedExtraSessionIsCompletedBySubmitAndReplacedWithFreshSnapshot() = runTest {
        importWords(3)
        makeDue(card(wordId = 1, Direction.SIDE_1_TO_SIDE_2).id)
        makeDue(card(wordId = 2, Direction.SIDE_1_TO_SIDE_2).id)
        val first = repository.openOrCreateExtraSession(today, now = now) as OpenSessionResult.Opened

        // Production path only: answering every item must mark the session complete.
        val reviewedAt = now.plusSeconds(30)
        first.items.forEach { item ->
            repository.submitExtraAnswer(item.id, ReviewAnswer(SelfAssessment.UNKNOWN, null, null), reviewedAt)
        }
        assertThat(studyDao.session(first.sessionId)!!.completedAt).isEqualTo(reviewedAt.toEpochMilli())

        // Ten minutes later the same cards are due again plus a new one: the drained session
        // must be replaced by a fresh snapshot instead of reopening with zero incomplete items.
        first.items.forEach { makeDue(it.cardId) }
        makeDue(card(wordId = 3, Direction.SIDE_1_TO_SIDE_2).id)
        val second = repository.openOrCreateExtraSession(today, now = reviewedAt) as OpenSessionResult.Opened

        assertThat(second.sessionId).isEqualTo(first.sessionId)
        assertThat(second.items.map { it.cardId }).hasSize(3)
        assertThat(second.items.map { it.cardId })
            .containsExactly(first.items[0].cardId, first.items[1].cardId, card(wordId = 3, Direction.SIDE_1_TO_SIDE_2).id)
        assertThat(repository.currentItem(second.sessionId)).isNotNull()
    }

    @Test fun firstAttemptSchedulesFromPriorStateAndAdvancesPosition() = runTest {
        importWords(2)
        val priorCard = card(wordId = 1, Direction.SIDE_1_TO_SIDE_2)
        makeDue(priorCard.id)
        val priorDueAt = studyDao.card(priorCard.id).dueAt
        val opened = repository.openOrCreateSession(today, target = 2, now = now) as OpenSessionResult.Opened
        val reviewedAt = now.plusSeconds(30)

        val feedback = repository.submitFirstAttempt(
            opened.items[0].id,
            ReviewAnswer(SelfAssessment.UNKNOWN, null, null),
            reviewedAt,
        ) as SubmissionResult.Feedback

        assertThat(feedback.answer).isEqualTo("side2-1")
        assertThat(feedback.partOfSpeech).isEqualTo("n.")
        assertThat(feedback.examples).containsExactly("example1-1", "example2-1", "example3-1").inOrder()
        assertThat(feedback.partOfSpeechCorrect).isNull()
        assertThat(feedback.meaningCorrect).isNull()

        val expected = scheduler.schedule(
            FsrsCardState(MemoryState(5.0, 5.0), priorReviewAt),
            FsrsRating.AGAIN,
            reviewedAt,
        )
        val updated = studyDao.card(priorCard.id)
        assertThat(updated.stability).isEqualTo(expected.state.stability)
        assertThat(updated.difficulty).isEqualTo(expected.state.difficulty)
        assertThat(updated.dueAt).isEqualTo(expected.dueAt.toEpochMilli())
        assertThat(updated.lastReviewAt).isEqualTo(reviewedAt.toEpochMilli())
        assertThat(updated.repetitions).isEqualTo(2)
        assertThat(updated.lapses).isEqualTo(1)

        val log = studyDao.logsForCard(priorCard.id).single()
        assertThat(log.sessionId).isEqualTo(opened.sessionId)
        assertThat(log.rating).isEqualTo(FsrsRating.AGAIN)
        assertThat(log.selfAssessment).isEqualTo(SelfAssessment.UNKNOWN)
        assertThat(log.partOfSpeechCorrect).isNull() // UNKNOWN carries no objective correctness
        assertThat(log.meaningCorrect).isNull()
        assertThat(log.reviewedAt).isEqualTo(reviewedAt.toEpochMilli())
        assertThat(log.preStability).isEqualTo(5.0)
        assertThat(log.preDifficulty).isEqualTo(5.0)
        assertThat(log.preDueAt).isEqualTo(priorDueAt)
        assertThat(log.stability).isEqualTo(expected.state.stability)
        assertThat(log.difficulty).isEqualTo(expected.state.difficulty)
        assertThat(log.dueAt).isEqualTo(expected.dueAt.toEpochMilli())
        assertThat(log.scheduledIntervalDays).isEqualTo(expected.intervalDays)

        val item = studyDao.item(opened.items[0].id)
        assertThat(item.completedAt).isEqualTo(reviewedAt.toEpochMilli())
        assertThat(item.firstScore).isEqualTo(0)
        assertThat(repository.currentItem(opened.sessionId)).isEqualTo(opened.items[1])

        val good = repository.submitFirstAttempt(
            opened.items[1].id,
            ReviewAnswer(SelfAssessment.KNOWN, true, true),
            reviewedAt,
        ) as SubmissionResult.Feedback
        assertThat(good.partOfSpeechCorrect).isTrue()
        assertThat(good.meaningCorrect).isTrue()

        val freshExpected = scheduler.schedule(null, FsrsRating.GOOD, reviewedAt)
        val freshCard = studyDao.card(opened.items[1].cardId)
        assertThat(freshCard.stability).isEqualTo(freshExpected.state.stability)
        assertThat(freshCard.difficulty).isEqualTo(freshExpected.state.difficulty)
        assertThat(freshCard.dueAt).isEqualTo(freshExpected.dueAt.toEpochMilli())
        assertThat(freshCard.repetitions).isEqualTo(1)
        assertThat(freshCard.lapses).isEqualTo(0)
        assertThat(studyDao.item(opened.items[1].id).firstScore).isEqualTo(1)
        assertThat(repository.currentItem(opened.sessionId)).isNull()

        val freshLog = studyDao.logsForCard(opened.items[1].cardId).single()
        assertThat(freshLog.selfAssessment).isEqualTo(SelfAssessment.KNOWN)
        assertThat(freshLog.partOfSpeechCorrect).isTrue()
        assertThat(freshLog.meaningCorrect).isTrue()
        assertThat(freshLog.preStability).isNull() // first review: no prior FSRS state
        assertThat(freshLog.preDifficulty).isNull()
        assertThat(freshLog.dueAt).isEqualTo(freshExpected.dueAt.toEpochMilli())
    }

    @Test fun duplicateFirstAttemptNeverLogsOrScoresTwice() = runTest {
        importWords(1)
        val opened = repository.openOrCreateSession(today, target = 1, now = now) as OpenSessionResult.Opened
        val item = opened.items.single()
        val reviewedAt = now.plusSeconds(30)
        repository.submitFirstAttempt(item.id, ReviewAnswer(SelfAssessment.KNOWN, true, true), reviewedAt)
        val cardAfterFirst = studyDao.card(item.cardId)
        val itemAfterFirst = studyDao.item(item.id)

        val second = repository.submitFirstAttempt(
            item.id,
            ReviewAnswer(SelfAssessment.UNKNOWN, null, null),
            reviewedAt.plusSeconds(60),
        )

        assertThat(second).isEqualTo(SubmissionResult.AlreadyCompleted)
        assertThat(studyDao.logsForCard(item.cardId)).hasSize(1)
        assertThat(studyDao.card(item.cardId)).isEqualTo(cardAfterFirst)
        assertThat(studyDao.item(item.id)).isEqualTo(itemAfterFirst)
    }

    @Test fun extraAnswerUpdatesFsrsAndLogButNeverScoreOrDailyResult() = runTest {
        importWords(2)
        val planned = repository.openOrCreateSession(today, target = 2, now = now) as OpenSessionResult.Opened
        val reviewedAt = now.plusSeconds(30)
        repository.submitFirstAttempt(planned.items[0].id, ReviewAnswer(SelfAssessment.FUZZY, true, true), reviewedAt)
        val plannedScored = studyDao.item(planned.items[0].id)
        val plannedPending = studyDao.item(planned.items[1].id)

        val dueCard = card(wordId = 2, Direction.SIDE_1_TO_SIDE_2)
        makeDue(dueCard.id)
        val extra = repository.openOrCreateExtraSession(today, now = reviewedAt) as OpenSessionResult.Opened
        val extraItem = extra.items.single()
        assertThat(extraItem.countsForScore).isFalse()

        val extraReviewedAt = reviewedAt.plusSeconds(60)
        val feedback = repository.submitExtraAnswer(
            extraItem.id,
            ReviewAnswer(SelfAssessment.KNOWN, false, true),
            extraReviewedAt,
        ) as SubmissionResult.Feedback
        assertThat(feedback.partOfSpeechCorrect).isFalse()
        assertThat(feedback.meaningCorrect).isTrue()

        val expected = scheduler.schedule(
            FsrsCardState(MemoryState(5.0, 5.0), priorReviewAt),
            FsrsRating.AGAIN,
            extraReviewedAt,
        )
        val updated = studyDao.card(dueCard.id)
        assertThat(updated.stability).isEqualTo(expected.state.stability)
        assertThat(updated.repetitions).isEqualTo(2)
        val log = studyDao.logsForCard(dueCard.id).single()
        assertThat(log.sessionId).isEqualTo(extra.sessionId)
        assertThat(log.rating).isEqualTo(FsrsRating.AGAIN)
        assertThat(log.selfAssessment).isEqualTo(SelfAssessment.KNOWN)
        assertThat(log.partOfSpeechCorrect).isFalse()
        assertThat(log.meaningCorrect).isTrue()

        val extraItemAfter = studyDao.item(extraItem.id)
        assertThat(extraItemAfter.completedAt).isEqualTo(extraReviewedAt.toEpochMilli())
        assertThat(extraItemAfter.firstScore).isNull()
        assertThat(studyDao.item(planned.items[0].id)).isEqualTo(plannedScored)
        assertThat(studyDao.item(planned.items[1].id)).isEqualTo(plannedPending)
        assertThat(database.historyDao().byDate(today.toString())).isNull()
    }

    @Test fun daoFailureAfterCardUpdateRollsBackCardLogAndItem() = runTest {
        importWords(1)
        val opened = repository.openOrCreateSession(today, target = 1, now = now) as OpenSessionResult.Opened
        val item = opened.items.single()
        val cardBefore = studyDao.card(item.cardId)
        val failing = StudyRepository(database, clock, settings = settings, studyDao = FailingReviewLogDao(studyDao))

        assertThrows(IllegalStateException::class.java) {
            runBlocking { failing.submitFirstAttempt(item.id, ReviewAnswer(SelfAssessment.KNOWN, true, true), now.plusSeconds(30)) }
        }

        assertThat(studyDao.card(item.cardId)).isEqualTo(cardBefore)
        assertThat(studyDao.logsForCard(item.cardId)).isEmpty()
        val itemAfter = studyDao.item(item.id)
        assertThat(itemAfter.completedAt).isNull()
        assertThat(itemAfter.firstScore).isNull()
    }

    @Test fun wrongSubmitMethodForItemKindIsRejected() = runTest {
        importWords(2)
        val planned = repository.openOrCreateSession(today, target = 1, now = now) as OpenSessionResult.Opened
        val plannedItem = planned.items.single()
        makeDue(card(wordId = 2, Direction.SIDE_1_TO_SIDE_2).id)
        val extra = repository.openOrCreateExtraSession(today, now = now) as OpenSessionResult.Opened
        val extraItem = extra.items.single()

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.submitFirstAttempt(extraItem.id, ReviewAnswer(SelfAssessment.UNKNOWN, null, null), now) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.submitExtraAnswer(plannedItem.id, ReviewAnswer(SelfAssessment.KNOWN, true, true), now) }
        }

        assertThat(studyDao.logsForCard(plannedItem.cardId)).isEmpty()
        assertThat(studyDao.logsForCard(extraItem.cardId)).isEmpty()
        assertThat(studyDao.item(plannedItem.id).completedAt).isNull()
        assertThat(studyDao.item(extraItem.id).completedAt).isNull()
    }

    private suspend fun importWords(count: Int) {
        wordRepository.upsert((1..count).map { sampleWord(it) })
    }

    private fun sampleWord(
        index: Int,
        examples: List<String> = listOf("example1-$index", "example2-$index", "example3-$index"),
        side1Distractors: List<String> = listOf("s1b-$index", "s1c-$index", "s1d-$index"),
        side2Distractors: List<String> = listOf("s2b-$index", "s2c-$index", "s2d-$index"),
    ) = ValidatedWordRow(
        side1 = "side1-$index",
        side2 = "side2-$index",
        partOfSpeech = "n.",
        examples = examples,
        side1Distractors = side1Distractors,
        side2Distractors = side2Distractors,
    )

    private suspend fun card(wordId: Long, direction: Direction) =
        studyDao.cardsForWord(wordId).single { it.direction == direction }

    /** Marks a card due with a full prior memory state so scheduling continues from it. */
    private suspend fun makeDue(cardId: Long) {
        studyDao.updateCard(
            studyDao.card(cardId).copy(
                repetitions = 1,
                stability = 5.0,
                difficulty = 5.0,
                lastReviewAt = priorReviewAt.toEpochMilli(),
                dueAt = now.toEpochMilli() - 1_000,
            ),
        )
    }

    private class FailingReviewLogDao(private val base: StudyDao) : StudyDao by base {
        override suspend fun insertReview(log: ReviewLogEntity): Long = error("forced review-log failure")
    }
}
