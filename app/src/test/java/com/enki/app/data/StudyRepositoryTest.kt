package com.enki.app.data

import androidx.test.core.app.ApplicationProvider
import com.enki.app.data.db.EnkiDatabase
import com.enki.app.data.db.SessionKind
import com.enki.app.data.db.StudyDao
import com.enki.app.data.db.WordDao
import com.enki.app.study.OptionBuilder
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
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
    private lateinit var repository: StudyRepository
    private val now = Instant.ofEpochMilli(1_769_472_000_000L)
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val today = LocalDate.of(2026, 10, 26)
    private val tomorrow = LocalDate.of(2026, 10, 27)
    private val optionBuilder = OptionBuilder()

    @Before fun setUp() {
        database = EnkiDatabase.inMemory(ApplicationProvider.getApplicationContext())
        wordDao = database.wordDao()
        studyDao = database.studyDao()
        wordRepository = WordRepository(database)
        repository = StudyRepository(database, clock)
    }

    @After fun tearDown() {
        database.close()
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

    private suspend fun makeDue(cardId: Long) {
        studyDao.updateCard(studyDao.card(cardId).copy(repetitions = 1, dueAt = now.toEpochMilli() - 1_000))
    }
}
