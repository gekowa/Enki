package com.enki.app.data

import androidx.test.core.app.ApplicationProvider
import com.enki.app.data.db.EnkiDatabase
import com.enki.app.data.db.StudyDao
import com.enki.app.data.db.WordDao
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Robolectric 4.16 supports up to SDK 36; app targets 37
class WordRepositoryTest {
    private lateinit var database: EnkiDatabase
    private lateinit var wordDao: WordDao
    private lateinit var studyDao: StudyDao
    private lateinit var repository: WordRepository
    private val fixedInstant = 1_769_472_000_000L

    @Before fun setUp() {
        database = EnkiDatabase.inMemory(ApplicationProvider.getApplicationContext())
        wordDao = database.wordDao()
        studyDao = database.studyDao()
        repository = WordRepository(database)
    }

    @After fun tearDown() {
        database.close()
    }

    @Test fun upsertPreservesBothCardStates() = runTest {
        val first = sampleWord(example1 = "First example")
        assertThat(repository.upsert(listOf(first))).isEqualTo(ImportSummary(added = 1, updated = 0, unchanged = 0, cardsCreated = 2))
        val forwardCardId = cardId(Direction.SIDE_1_TO_SIDE_2)
        val dueAtBefore = studyDao.card(forwardCardId).dueAt
        studyDao.setMemory(forwardCardId, 3.5, 4.0, fixedInstant)

        val updated = repository.upsert(listOf(sampleWord(example1 = "Changed example")))

        assertThat(updated).isEqualTo(ImportSummary(added = 0, updated = 1, unchanged = 0, cardsCreated = 0))
        assertThat(wordDao.count()).isEqualTo(1)
        val word = wordDao.all().single()
        assertThat(word.examples).containsExactly("Changed example", "Second example").inOrder()
        assertThat(studyDao.cardsForWord(word.id)).hasSize(2)
        val preserved = studyDao.card(forwardCardId)
        assertThat(preserved.stability).isEqualTo(3.5)
        assertThat(preserved.difficulty).isEqualTo(4.0)
        assertThat(preserved.dueAt).isEqualTo(dueAtBefore)
        assertThat(preserved.lastReviewAt).isEqualTo(fixedInstant)
        assertThat(preserved.repetitions).isEqualTo(0)
        assertThat(preserved.lapses).isEqualTo(0)
    }

    @Test fun identicalReimportCountsAsUnchanged() = runTest {
        repository.upsert(listOf(sampleWord()))
        assertThat(repository.upsert(listOf(sampleWord()))).isEqualTo(ImportSummary(added = 0, updated = 0, unchanged = 1, cardsCreated = 0))
        assertThat(wordDao.count()).isEqualTo(1)
    }

    @Test fun newWordCreatesExactlyBothDirections() = runTest {
        repository.upsert(listOf(sampleWord()))
        assertThat(studyDao.cardsForWord(wordDao.all().single().id).map { it.direction })
            .containsExactly(Direction.SIDE_1_TO_SIDE_2, Direction.SIDE_2_TO_SIDE_1)
            .inOrder()
    }

    private fun sampleWord(example1: String = "First example") = ValidatedWordRow(
        side1 = "one",
        side2 = "uno",
        partOfSpeech = "noun",
        examples = listOf(example1, "Second example"),
        side1Distractors = listOf("two", "three", "four"),
        side2Distractors = listOf("dos", "tres", "cuatro"),
    )

    private suspend fun cardId(direction: Direction): Long =
        studyDao.cardsForWord(wordDao.all().single().id).single { it.direction == direction }.id
}
