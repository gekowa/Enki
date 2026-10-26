package com.enki.app.ui.home

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.enki.app.R
import com.enki.app.data.HistoryRepository
import com.enki.app.data.OpenSessionResult
import com.enki.app.data.StudyRepository
import com.enki.app.data.WordRepository
import com.enki.app.data.ValidatedWordRow
import com.enki.app.data.db.DailyResultEntity
import com.enki.app.data.db.EnkiDatabase
import com.enki.app.settings.SettingsRepository
import com.enki.app.study.ReviewAnswer
import com.enki.app.study.SelfAssessment
import com.enki.app.study.StarThresholds
import com.google.common.truth.Truth.assertThat
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Robolectric 4.16 supports up to SDK 36; app targets 37
class HomeViewModelTest {
    private lateinit var database: EnkiDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var studyRepository: StudyRepository
    private lateinit var historyRepository: HistoryRepository
    private val now = Instant.ofEpochMilli(1_769_472_000_000L)
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val today = LocalDate.now(clock)
    private val correct = ReviewAnswer(SelfAssessment.KNOWN, partOfSpeechCorrect = true, meaningCorrect = true)
    private val wrong = ReviewAnswer(SelfAssessment.UNKNOWN, partOfSpeechCorrect = null, meaningCorrect = null)

    @OptIn(ExperimentalCoroutinesApi::class)
    @Before fun setUp() {
        database = EnkiDatabase.inMemory(ApplicationProvider.getApplicationContext())
        settings = SettingsRepository(ApplicationProvider.getApplicationContext())
        studyRepository = StudyRepository(database, clock, settings = settings)
        historyRepository = HistoryRepository(database)
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @After fun tearDown() {
        Dispatchers.resetMain()
        database.close()
    }

    @Test fun normalPlanCountsFollowSettingsTarget() = runBlocking {
        settings.update(dailyTarget = 3, thresholds = StarThresholds(40, 60, 75, 90))
        seedWords(5) // 10 new cards, nothing due

        val state = awaitLoaded()

        assertThat(state.target).isEqualTo(3)
        assertThat(state.plannedCount).isEqualTo(3)
        assertThat(state.dueCount).isEqualTo(0)
        assertThat(state.newCount).isEqualTo(10)
        assertThat(state.extraDueCount).isEqualTo(0)
        assertThat(state.resumed).isFalse()
    }

    @Test fun dueOverflowBecomesSuggestedExtraPractice() = runBlocking {
        settings.update(dailyTarget = 2, thresholds = StarThresholds(40, 60, 75, 90))
        seedWords(5)
        repeat(3) { index -> makeDue(cardIdFor(index + 1)) }

        val state = awaitLoaded()

        assertThat(state.dueCount).isEqualTo(3)
        assertThat(state.plannedCount).isEqualTo(2)
        assertThat(state.extraDueCount).isEqualTo(1)
    }

    @Test fun emptyLibraryShowsNoCardsAndNeverEmitsNavigation() {
        val state = awaitLoaded()

        assertThat(state.loading).isFalse()
        assertThat(state.plannedCount).isEqualTo(0)
        assertThat(state.resumed).isFalse()
        assertThat(state.dayCompleted).isFalse()

        viewModel.onStartClicked()

        assertThat(viewModel.navigation.tryReceive().isFailure).isTrue()
    }

    @Test fun unfinishedSessionShowsFrozenPlanAndResumes() = runBlocking {
        settings.update(dailyTarget = 4, thresholds = StarThresholds(40, 60, 75, 90))
        seedWords(2)
        val opened = studyRepository.openOrCreateSession(today, 4) as OpenSessionResult.Opened
        studyRepository.submitFirstAttempt(opened.items.first().id, correct)

        val state = awaitLoaded()

        assertThat(state.resumed).isTrue()
        assertThat(state.dayCompleted).isFalse()
        // The plan is the frozen session, not today's shrunken live pool.
        assertThat(state.plannedCount).isEqualTo(4)

        viewModel.onStartClicked()

        assertThat(viewModel.navigation.tryReceive().isSuccess).isTrue()
    }

    @Test fun completedDayMarksDoneAndBlocksStartNavigation() = runBlocking {
        settings.update(dailyTarget = 2, thresholds = StarThresholds(40, 60, 75, 90))
        seedWords(1)
        val opened = studyRepository.openOrCreateSession(today, 2) as OpenSessionResult.Opened
        opened.items.forEach { studyRepository.submitFirstAttempt(it.id, wrong) }

        val state = awaitLoaded()

        assertThat(state.dayCompleted).isTrue()
        assertThat(state.resumed).isFalse()
        assertThat(state.plannedCount).isEqualTo(2)

        viewModel.onStartClicked()

        assertThat(viewModel.navigation.tryReceive().isFailure).isTrue()
    }

    @Test fun recentSummaryAveragesCompletedDaysInsideWindowOnly() {
        insertResult(today, percentage = 100)
        insertResult(today.minusDays(1), percentage = 80)
        insertResult(today.minusDays(7), percentage = 0) // outside [today-6, today]

        val state = awaitLoaded()

        assertThat(state.summary.averagePercentage).isEqualTo(90)
        assertThat(state.summary.completedDays).isEqualTo(2)
    }

    @Test fun homeLabelsCountCardsNotWords() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        assertThat(context.getString(R.string.home_target_format, 40)).isEqualTo("今日目标：40 张卡")
        assertThat(context.getString(R.string.home_plan_format, 3)).isEqualTo("今日计划：3 张卡")
        listOf(
            R.string.home_target_format,
            R.string.home_plan_format,
            R.string.home_due_format,
            R.string.home_new_format,
            R.string.home_extra_format,
        ).forEach { res ->
            assertThat(context.getString(res, 1)).doesNotContain("个单词")
        }
    }

    private lateinit var viewModel: HomeViewModel

    private fun awaitLoaded(): HomeUiState {
        if (!::viewModel.isInitialized) {
            viewModel = HomeViewModel(studyRepository, settings, historyRepository, clock)
        }
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            val state = viewModel.uiState.value
            if (!state.loading) return state
            Thread.sleep(10)
        }
        error("home state never loaded; last=${viewModel.uiState.value}")
    }

    private suspend fun seedWords(count: Int) {
        WordRepository(database).upsert((1..count).map { sampleWord(it) })
    }


    private fun sampleWord(index: Int) = ValidatedWordRow(
        side1 = "side1-$index",
        side2 = "side2-$index",
        partOfSpeech = "n.",
        examples = listOf("example1-$index", "example2-$index", "example3-$index"),
        side1Distractors = listOf("s1b-$index", "s1c-$index", "s1d-$index"),
        side2Distractors = listOf("s2b-$index", "s2c-$index", "s2d-$index"),
    )

    /** Gives word N's forward card a due memory state so it counts as due today. */
    private suspend fun makeDue(cardId: Long) {
        val card = database.studyDao().card(cardId)
        database.studyDao().updateCard(
            card.copy(
                repetitions = 1,
                stability = 5.0,
                difficulty = 5.0,
                lastReviewAt = now.minusSeconds(172_800).toEpochMilli(),
                dueAt = now.toEpochMilli() - 1_000,
            ),
        )
    }

    private suspend fun cardIdFor(wordIndex: Int): Long =
        database.studyDao().cardsForWord(wordIndex.toLong())
            .single { it.direction == com.enki.app.data.Direction.SIDE_1_TO_SIDE_2 }
            .id

    private fun insertResult(localDate: LocalDate, percentage: Int) = runBlocking {
        database.historyDao().insert(
            DailyResultEntity(
                localDate = localDate.toString(),
                correctCount = percentage / 10,
                plannedCount = 10,
                percentage = percentage,
                stars = 3,
                twoStarThreshold = 40,
                threeStarThreshold = 60,
                fourStarThreshold = 75,
                fiveStarThreshold = 90,
                createdAt = now.toEpochMilli(),
            ),
        )
    }
}
