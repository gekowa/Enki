package com.enki.app.data

import androidx.test.core.app.ApplicationProvider
import com.enki.app.data.db.DailyResultEntity
import com.enki.app.data.db.EnkiDatabase
import com.enki.app.data.db.StudyDao
import com.enki.app.data.db.WordDao
import com.enki.app.settings.SettingsRepository
import com.enki.app.study.ReviewAnswer
import com.enki.app.study.SelfAssessment
import com.enki.app.study.StarThresholds
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Robolectric 4.16 supports up to SDK 36; app targets 37
class HistoryRepositoryTest {
    private lateinit var database: EnkiDatabase
    private lateinit var wordDao: WordDao
    private lateinit var studyDao: StudyDao
    private lateinit var settings: SettingsRepository
    private lateinit var repository: StudyRepository
    private lateinit var history: HistoryRepository
    private val now = Instant.ofEpochMilli(1_769_472_000_000L)
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val today = LocalDate.of(2026, 10, 26)
    private val oct19 = LocalDate.of(2026, 10, 19)
    private val oct20 = LocalDate.of(2026, 10, 20)
    private val oct21 = LocalDate.of(2026, 10, 21)
    private val oct22 = LocalDate.of(2026, 10, 22)
    private val oct23 = LocalDate.of(2026, 10, 23)
    private val oct24 = LocalDate.of(2026, 10, 24)
    private val oct25 = LocalDate.of(2026, 10, 25)
    private val correct = ReviewAnswer(SelfAssessment.KNOWN, partOfSpeechCorrect = true, meaningCorrect = true)
    private val wrong = ReviewAnswer(SelfAssessment.UNKNOWN, partOfSpeechCorrect = null, meaningCorrect = null)

    @Before fun setUp() {
        database = EnkiDatabase.inMemory(ApplicationProvider.getApplicationContext())
        wordDao = database.wordDao()
        studyDao = database.studyDao()
        settings = SettingsRepository(ApplicationProvider.getApplicationContext())
        repository = StudyRepository(database, clock, settings = settings)
        history = HistoryRepository(database)
    }

    @After fun tearDown() {
        database.close()
    }

    @Test fun completingPlannedDaySettlesExactlyOneResultWithThresholdSnapshot() = runTest {
        settings.update(dailyTarget = 25, thresholds = StarThresholds(30, 50, 70, 90))
        importWords(2)

        val settled = completePlannedDay(today, answers = listOf(wrong, correct))

        assertThat(settled.localDate).isEqualTo(today.toString())
        assertThat(settled.correctCount).isEqualTo(1)
        assertThat(settled.plannedCount).isEqualTo(2)
        assertThat(settled.percentage).isEqualTo(50)
        assertThat(settled.stars).isEqualTo(3) // 50 >= three-star threshold 50
        assertThat(settled.twoStarThreshold).isEqualTo(30)
        assertThat(settled.threeStarThreshold).isEqualTo(50)
        assertThat(settled.fourStarThreshold).isEqualTo(70)
        assertThat(settled.fiveStarThreshold).isEqualTo(90)
        assertThat(history.month(YearMonth.from(today))).hasSize(1)
    }

    @Test fun preExistingResultIsReturnedWithoutRecalculation() = runTest {
        importWords(1)
        val preexistingId = database.historyDao().insert(
            DailyResultEntity(
                localDate = today.toString(),
                correctCount = 0,
                plannedCount = 1,
                percentage = 0,
                stars = 5,
                twoStarThreshold = 40,
                threeStarThreshold = 60,
                fourStarThreshold = 75,
                fiveStarThreshold = 90,
                createdAt = 1L,
            ),
        )

        val settled = completePlannedDay(today, answers = listOf(correct))

        assertThat(settled.id).isEqualTo(preexistingId)
        assertThat(settled.stars).isEqualTo(5)
        assertThat(settled.percentage).isEqualTo(0)
        assertThat(history.month(YearMonth.from(today))).hasSize(1)
    }

    @Test fun changingThresholdsAfterSettlementNeverRescores() = runTest {
        importWords(2)
        val settled = completePlannedDay(today, answers = listOf(wrong, correct)) // 50% -> 2 stars

        settings.update(dailyTarget = 50, thresholds = StarThresholds(10, 20, 30, 40))

        val stored = database.historyDao().byDate(today.toString())
        assertThat(stored).isEqualTo(settled)
        assertThat(stored!!.stars).isEqualTo(2)
        assertThat(stored.twoStarThreshold).isEqualTo(40)
        assertThat(history.recentSevenDays(today)).isEqualTo(SevenDaySummary(averagePercentage = 50, completedDays = 1))
    }

    @Test fun monthShowsCompletedAndIncompletePlannedDaysOnly() = runTest {
        importWords(3)

        // An incomplete PLANNED day shows as one unfinished row.
        val partial = repository.openOrCreateSession(oct24, target = 2, now = now) as OpenSessionResult.Opened
        repository.submitFirstAttempt(partial.items[0].id, correct, reviewedAt = now)

        // A finished EXTRA session on the same day adds no row and completes nothing.
        makeDue(card(wordId = 3, Direction.SIDE_1_TO_SIDE_2).id)
        val extra = repository.openOrCreateExtraSession(oct24, now = now) as OpenSessionResult.Opened
        extra.items.forEach { repository.submitExtraAnswer(it.id, correct, reviewedAt = now) }

        // An EXTRA-only day (no planned session) stays absent entirely.
        makeDue(card(wordId = 2, Direction.SIDE_1_TO_SIDE_2).id)
        val extraOnly = repository.openOrCreateExtraSession(oct23, now = now) as OpenSessionResult.Opened
        extraOnly.items.forEach { repository.submitExtraAnswer(it.id, correct, reviewedAt = now) }

        // A completed planned day shows its score.
        completePlannedDay(today, answers = listOf(correct))

        val rows = history.month(YearMonth.from(today))
        assertThat(rows.map { it.localDate }).containsExactly(today, oct24).inOrder()
        val completedRow = rows.first()
        assertThat(completedRow.correctCount).isEqualTo(1)
        assertThat(completedRow.plannedCount).isEqualTo(1)
        assertThat(completedRow.percentage).isEqualTo(100)
        assertThat(completedRow.stars).isEqualTo(5)
        val incompleteRow = rows.last()
        assertThat(incompleteRow.localDate).isEqualTo(oct24)
        assertThat(incompleteRow.correctCount).isNull()
        assertThat(incompleteRow.plannedCount).isNull()
        assertThat(incompleteRow.percentage).isNull()
        assertThat(incompleteRow.stars).isNull()
    }

    @Test fun recentSevenDaysAveragesCompletedDaysOnly() = runTest {
        importWords(3)

        completePlannedDay(oct19, answers = listOf(correct)) // outside the 7-day window
        completePlannedDay(oct20, answers = listOf(correct)) // 100%
        completePlannedDay(oct21, answers = listOf(wrong)) // 0%
        completePlannedDay(oct22, answers = listOf(correct, wrong)) // 50%

        // In window but never completed: excluded from the average.
        repository.openOrCreateSession(oct23, target = 1, now = now)

        val summary = history.recentSevenDays(today)

        assertThat(summary).isEqualTo(SevenDaySummary(averagePercentage = 50, completedDays = 3))
    }

    @Test fun emptyWeekReportsZeroAverageAndDays() = runTest {
        assertThat(history.recentSevenDays(today))
            .isEqualTo(SevenDaySummary(averagePercentage = 0, completedDays = 0))
    }

    @Test fun zoneChangeAfterSettlementKeepsStoredLocalDateAndStars() = runTest {
        importWords(2)
        val settled = completePlannedDay(oct25, answers = listOf(wrong, correct)) // 50% -> 2 stars
        val partial = repository.openOrCreateSession(oct24, target = 2, now = now) as OpenSessionResult.Opened
        repository.submitFirstAttempt(partial.items[0].id, correct, reviewedAt = now)

        // Same instant watched from UTC-11: a different calendar day.
        val shiftedZone = Clock.fixed(now, ZoneOffset.ofHours(-11))
        val shifted = StudyRepository(database, shiftedZone, settings = settings)
        val shiftedToday = LocalDate.now(shiftedZone)
        assertThat(LocalDate.now(clock)).isNotEqualTo(shiftedToday)

        // Completing the remaining item under the shifted zone settles under the frozen date.
        shifted.submitFirstAttempt(partial.items[1].id, correct, reviewedAt = now)

        val oct24Result = database.historyDao().byDate(oct24.toString())
        assertThat(oct24Result).isNotNull()
        assertThat(oct24Result!!.correctCount).isEqualTo(2)
        assertThat(oct24Result.plannedCount).isEqualTo(2)
        assertThat(oct24Result.percentage).isEqualTo(100)
        assertThat(oct24Result.stars).isEqualTo(5)

        // The earlier settlement is untouched and nothing lands on the shifted zone's today.
        assertThat(database.historyDao().byDate(oct25.toString())).isEqualTo(settled)
        assertThat(database.historyDao().byDate(shiftedToday.toString())).isNull()

        val rows = HistoryRepository(database).month(YearMonth.from(today))
        assertThat(rows.map { it.localDate }).containsExactly(oct25, oct24).inOrder()
    }

    private suspend fun completePlannedDay(
        localDate: LocalDate,
        answers: List<ReviewAnswer>,
    ): DailyResultEntity {
        val opened = repository.openOrCreateSession(localDate, target = answers.size, now = now)
            as OpenSessionResult.Opened
        assertThat(opened.items).hasSize(answers.size)
        opened.items.forEachIndexed { index, item ->
            repository.submitFirstAttempt(item.id, answers[index], reviewedAt = now)
        }
        return database.historyDao().byDate(localDate.toString()) ?: error("day $localDate was not settled")
    }

    private suspend fun importWords(count: Int) {
        WordRepository(database).upsert(
            (1..count).map { index ->
                ValidatedWordRow(
                    side1 = "side1-$index",
                    side2 = "side2-$index",
                    partOfSpeech = "n.",
                    examples = listOf("example1-$index", "example2-$index", "example3-$index"),
                    side1Distractors = listOf("s1b-$index", "s1c-$index", "s1d-$index"),
                    side2Distractors = listOf("s2b-$index", "s2c-$index", "s2d-$index"),
                )
            },
        )
    }

    private suspend fun card(wordId: Long, direction: Direction) =
        studyDao.cardsForWord(wordId).single { it.direction == direction }

    private suspend fun makeDue(cardId: Long) {
        studyDao.updateCard(
            studyDao.card(cardId).copy(
                repetitions = 1,
                stability = 5.0,
                difficulty = 5.0,
                lastReviewAt = now.minusSeconds(172_800).toEpochMilli(),
                dueAt = now.toEpochMilli() - 1_000,
            ),
        )
    }
}
