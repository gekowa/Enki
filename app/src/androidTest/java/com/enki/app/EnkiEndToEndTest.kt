package com.enki.app

import android.content.Context
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.AndroidJUnit4
import com.enki.app.data.OpenSessionResult
import com.enki.app.importing.ImportResult
import com.enki.app.settings.SettingsRepository
import com.enki.app.study.StarThresholds
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.time.LocalDate

/**
 * One deterministic critical-path run through the real [MainActivity] nav graph and the real
 * persisted app container: import -> planned study (UNKNOWN + KNOWN) -> mid-session relaunch
 * resumes the frozen item -> completion (1 / 2, 50%, two stars) -> extra practice -> immutable
 * history across relaunch and threshold changes.
 *
 * The relaunch between phases fully destroys the Activity (not [ActivityScenario.recreate],
 * which retains ViewModels), so resumption is proven through the persisted session, exactly
 * like process death (design spec §5.2, acceptance #10).
 */
@RunWith(AndroidJUnit4::class)
class EnkiEndToEndTest {

    private val today: LocalDate get() = LocalDate.now()

    @Test
    fun sharedBackButtonCoversDestinationsAndStudyConfirmation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as EnkiApplication
        val container = app.appContainer
        runBlocking {
            container.database.clearAllTables()
            val bytes = instrumentation.context.assets.open(FIXTURE_ASSET).use { it.readBytes() }
            container.csvImporter.import(ByteArrayInputStream(bytes), bytes.size.toLong())
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertThat(activity.findViewById<View>(R.id.main_back).visibility).isEqualTo(View.GONE)
            }

            onView(withId(R.id.home_history)).perform(click())
            awaitDisplayed(R.id.main_back)
            onView(withId(R.id.main_back)).perform(click())
            awaitDisplayed(R.id.home_history)

            onView(withId(R.id.home_settings)).perform(click())
            awaitDisplayed(R.id.main_back)
            onView(withId(R.id.settings_import)).perform(click())
            awaitDisplayed(R.id.main_back)
            onView(withId(R.id.main_back)).perform(click())
            awaitDisplayed(R.id.settings_import)
            onView(withId(R.id.main_back)).perform(click())
            awaitDisplayed(R.id.home_settings)

            onView(withId(R.id.home_start)).perform(click())
            awaitDisplayed(R.id.study_assessment_unknown)
            onView(withId(R.id.main_back)).perform(click())
            awaitViewText(app.getString(R.string.study_exit_title))
            onView(withText(R.string.study_exit_keep)).perform(click())
            awaitDisplayed(R.id.study_assessment_unknown)

            onView(withId(R.id.main_back)).perform(click())
            awaitViewText(app.getString(R.string.study_exit_title))
            onView(withText(R.string.study_exit_leave)).perform(click())
            awaitDisplayed(R.id.home_start)

            scenario.onActivity { activity ->
                androidx.navigation.Navigation.findNavController(activity, R.id.nav_host)
                    .navigate(R.id.completionFragment)
            }
            awaitDisplayed(R.id.main_back)
            onView(withId(R.id.main_back)).perform(click())
            awaitDisplayed(R.id.home_start)
        }
    }

    @Test
    fun criticalPathFromImportToImmutableHistory() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as EnkiApplication
        val container = app.appContainer

        // ---- Phase 1: clear app data, import the fixture through the app's own importer, open today at target 2.
        val forwardCardId = runBlocking {
            // Reset persisted app state. Room never transparently reopens after close(),
            // so clear rows through the open connection instead of deleting files.
            container.database.clearAllTables()
            app.getSharedPreferences(SettingsRepository.PREFS_NAME, Context.MODE_PRIVATE)
                .edit().clear().commit()

            val bytes = instrumentation.context.assets.open(FIXTURE_ASSET).use { it.readBytes() }
            val imported = container.csvImporter.import(ByteArrayInputStream(bytes), bytes.size.toLong())
            val summary = (imported as ImportResult.Success).summary
            assertThat(summary.added).isEqualTo(2)
            assertThat(summary.cardsCreated).isEqualTo(4)

            container.settingsRepository.update(dailyTarget = 2, thresholds = StarThresholds(40, 60, 75, 90))

            val opened = container.studyRepository.openOrCreateSession(today, target = 2)
            val items = (opened as OpenSessionResult.Opened).items
            // Two directions of the first word, each frozen with its own prompt/answer/options.
            assertThat(items).hasSize(2)
            assertThat(items[0].prompt).isEqualTo(WORD_1_SIDE_1)
            assertThat(items[0].answer).isEqualTo(WORD_1_SIDE_2)
            assertThat(items[1].prompt).isEqualTo(WORD_1_SIDE_2)
            assertThat(items[1].answer).isEqualTo(WORD_1_SIDE_1)
            assertThat(items[0].partOfSpeechOptions).contains(PART_OF_SPEECH)
            assertThat(items[1].partOfSpeechOptions).contains(PART_OF_SPEECH)
            assertThat(items[0].meaningOptions).containsExactly(WORD_1_SIDE_2, "梨子", "香蕉", "橙子")
            assertThat(items[1].meaningOptions).containsExactly(WORD_1_SIDE_1, "apply", "ample", "maple")
            items[0].cardId
        }

        var capturedOptions: StudyOptions? = null

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            // ---- Phase 2: Home resumes the frozen session; item 1 answered UNKNOWN (skips the quiz).
            awaitDisplayed(R.id.home_start)
            onView(withId(R.id.home_start)).perform(click())

            awaitText(R.id.study_prompt, WORD_1_SIDE_1)
            awaitText(R.id.study_progress, "1/2")
            onView(withId(R.id.study_assessment_unknown)).perform(click())
            awaitDisplayed(R.id.study_continue)
            onView(withId(R.id.study_continue)).perform(click())

            // Backdate the AGAIN card past its 10-minute delay so it re-enters the due pool,
            // making extra practice available without wall-clock waiting.
            runBlocking {
                val dao = container.database.studyDao()
                dao.updateCard(dao.card(forwardCardId).copy(dueAt = System.currentTimeMillis() - 1_000))
            }

            // ---- Phase 3: item 2 via KNOWN; capture the frozen options before relaunching.
            awaitText(R.id.study_prompt, WORD_1_SIDE_2)
            awaitText(R.id.study_progress, "2/2")
            onView(withId(R.id.study_assessment_known)).perform(click())
            awaitDisplayed(R.id.study_pos_row)
            capturedOptions = readStudyOptions(scenario)
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            // ---- Phase 4: relaunch resumes the same frozen item: identical prompt and option order.
            awaitDisplayed(R.id.home_start)
            onView(withId(R.id.home_start)).perform(click())
            awaitText(R.id.study_prompt, WORD_1_SIDE_2)
            awaitText(R.id.study_progress, "2/2")
            onView(withId(R.id.study_assessment_known)).perform(click())
            awaitDisplayed(R.id.study_pos_row)
            assertThat(readStudyOptions(scenario)).isEqualTo(capturedOptions)

            // Both objective answers correct: part of speech, then meaning.
            onView(buttonWithText(PART_OF_SPEECH)).perform(click())
            awaitMeaningUnlocked()
            onView(buttonWithText(WORD_1_SIDE_1)).perform(click())
            awaitDisplayed(R.id.study_continue)
            onView(withId(R.id.study_continue)).perform(click())

            // ---- Phase 5: completion shows 1 / 2, 50%, two stars under default thresholds.
            awaitText(R.id.completion_score, app.getString(R.string.completion_score_format, 1, 2))
            awaitText(R.id.completion_percent, app.getString(R.string.completion_percent_format, 50))
            awaitText(R.id.completion_stars, "★★☆☆☆")

            val settled = runBlocking { container.database.historyDao().byDate(today.toString()) }
            assertThat(settled!!.stars).isEqualTo(2)
            val cardBeforeExtra = runBlocking { container.database.studyDao().card(forwardCardId) }

            // ---- Phase 6: extra practice advances FSRS but never touches the settled result.
            awaitText(R.id.completion_extra, app.getString(R.string.completion_extra_format, 1))
            onView(withId(R.id.completion_extra)).perform(click())

            awaitText(R.id.study_prompt, WORD_1_SIDE_1)
            awaitText(R.id.study_progress, "1/1")
            onView(withId(R.id.study_assessment_known)).perform(click())
            awaitDisplayed(R.id.study_pos_row)
            onView(buttonWithText(PART_OF_SPEECH)).perform(click())
            awaitMeaningUnlocked()
            onView(buttonWithText(WORD_1_SIDE_2)).perform(click())
            awaitDisplayed(R.id.study_continue)
            onView(withId(R.id.study_continue)).perform(click())
            // EXTRA completion returns Home with the day done.
            awaitDisplayed(R.id.home_done)

            runBlocking {
                val dao = container.database.studyDao()
                val card = dao.card(forwardCardId)
                assertThat(card.repetitions).isEqualTo(cardBeforeExtra.repetitions + 1)
                assertThat(card.stability).isNotEqualTo(cardBeforeExtra.stability)
                assertThat(card.difficulty).isNotEqualTo(cardBeforeExtra.difficulty)
                assertThat(dao.logsForCard(forwardCardId)).hasSize(2)
                // Byte-for-byte identical settled result after extra practice.
                assertThat(container.database.historyDao().byDate(today.toString())).isEqualTo(settled)
            }

            // ---- Phase 7: later threshold changes never rewrite the stored day.
            runBlocking {
                container.settingsRepository.update(
                    dailyTarget = 2,
                    thresholds = StarThresholds(two = 10, three = 20, four = 30, five = 40),
                )
                assertThat(container.database.historyDao().byDate(today.toString())).isEqualTo(settled)
            }
        }

        // ---- Phase 8: relaunch and read History; the same two-star day survives.
        ActivityScenario.launch(MainActivity::class.java).use { _ ->
            awaitText(R.id.home_summary, app.getString(R.string.history_summary_format, 50, 1))
            awaitDisplayed(R.id.home_done)
            onView(withId(R.id.home_history)).perform(click())
            awaitViewText(today.toString())
            awaitViewText(app.getString(R.string.history_score_format, 1, 2, 50))
            awaitViewText("★★☆☆☆")
        }
    }

    /** Frozen option snapshot shown on the study screen, compared across Activity relaunch. */
    private data class StudyOptions(
        val prompt: String,
        val progress: String,
        val partOfSpeech: List<String>,
        val meanings: List<String>,
    )

    private fun readStudyOptions(scenario: ActivityScenario<MainActivity>): StudyOptions {
        val result = arrayOfNulls<StudyOptions>(1)
        scenario.onActivity { activity ->
            result[0] = StudyOptions(
                prompt = activity.findViewById<TextView>(R.id.study_prompt).text.toString(),
                progress = activity.findViewById<TextView>(R.id.study_progress).text.toString(),
                partOfSpeech = PART_BUTTON_IDS.map { activity.findViewById<Button>(it).text.toString() },
                meanings = MEANING_BUTTON_IDS.map { activity.findViewById<Button>(it).text.toString() },
            )
        }
        return result[0]!!
    }

    private fun buttonWithText(text: String) =
        allOf(withText(text), isAssignableFrom(Button::class.java), isDisplayed())

    /** Coroutines and Room settle off the main thread, so poll instead of assuming. */
    private fun awaitDisplayed(id: Int) = awaitCondition { onView(withId(id)).check(matches(isDisplayed())) }

    private fun awaitText(id: Int, text: String) = awaitCondition {
        onView(withId(id)).check(matches(withText(text)))
    }

    private fun awaitViewText(text: String) = awaitCondition {
        onView(withText(text)).check(matches(isDisplayed()))
    }

    private fun awaitMeaningUnlocked() = awaitCondition {
        onView(withId(R.id.study_meaning_0)).check(matches(isEnabled()))
    }

    private fun awaitCondition(condition: () -> Unit) {
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline) {
            try {
                condition()
                return
            } catch (_: Throwable) { // Espresso failures are AssertionError, not Exception
                Thread.sleep(100)
            }
        }
        throw AssertionError("condition never met within 15s")
    }

    private companion object {
        const val FIXTURE_ASSET = "sample_words.csv"
        const val WORD_1_SIDE_1 = "apple"
        const val WORD_1_SIDE_2 = "苹果"
        const val PART_OF_SPEECH = "n."
        val PART_BUTTON_IDS = listOf(
            R.id.study_pos_0, R.id.study_pos_1, R.id.study_pos_2, R.id.study_pos_3,
        )
        val MEANING_BUTTON_IDS = listOf(
            R.id.study_meaning_0, R.id.study_meaning_1, R.id.study_meaning_2, R.id.study_meaning_3,
        )
    }
}
