package com.enki.app.ui.study

import android.content.pm.ActivityInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.enki.app.data.HistoryRepository
import androidx.core.view.ViewCompat
import androidx.fragment.app.FragmentFactory
import androidx.fragment.app.testing.FragmentScenario
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.AndroidJUnit4
import com.enki.app.MainActivity
import com.enki.app.R
import com.enki.app.data.StudyRepository
import com.enki.app.data.ValidatedWordRow
import com.enki.app.data.WordRepository
import com.enki.app.settings.SettingsRepository
import com.enki.app.data.db.EnkiDatabase
import com.enki.app.ui.common.EnkiViewModelFactory
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class StudyFragmentTest {

    private lateinit var database: EnkiDatabase
    private val clock = Clock.fixed(Instant.ofEpochMilli(1_769_472_000_000L), ZoneOffset.UTC)

    @Before fun setUp() {
        database = EnkiDatabase.inMemory(InstrumentationRegistry.getInstrumentation().targetContext)
    }

    @After fun tearDown() {
        if (::scenario.isInitialized) scenario.close()
        database.close()
    }

    @Test fun hostActivityLocksPortrait() {
        // The only real portrait guarantee: MainActivity (which hosts the nav graph
        // containing the study screen) pins its requested orientation.
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertThat(activity.requestedOrientation)
                    .isEqualTo(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
            }
        }
    }

    @Test fun quizRowsFollowApprovedDimensions() {
        runBlocking { seed(sampleWord(side1 = "pneumonoultramicroscopicsilicovolcanoconiosis")) }
        launchStudy()
        awaitDisplayed(R.id.study_assessment_fuzzy)
        onView(withId(R.id.study_assessment_fuzzy)).perform(click())
        awaitDisplayed(R.id.study_pos_row)

        scenario.onFragment { fragment ->
            val activity = fragment.requireActivity()
            val posButtons = buttons(
                activity,
                R.id.study_pos_0, R.id.study_pos_1, R.id.study_pos_2, R.id.study_pos_3,
            )
            // Four equal 25% columns.
            assertThat(posButtons.map { it.measuredWidth }.toSet()).hasSize(1)
            assertThat(posButtons.all { it.measuredHeight >= dp(activity, 48) }).isTrue()

            val meaningGroup = activity.findViewById<LinearLayout>(R.id.study_meaning_group)
            val meaningButtons = buttons(
                activity,
                R.id.study_meaning_0, R.id.study_meaning_1, R.id.study_meaning_2, R.id.study_meaning_3,
            )
            // Four full-width options are immediately enabled in either selection order.
            meaningButtons.forEach { button ->
                assertThat(button.isEnabled).isTrue()
                assertThat(ViewCompat.getStateDescription(button)).isNull()
                assertThat(button.contentDescription).isEqualTo(button.text.toString())
                val params = button.layoutParams as LinearLayout.LayoutParams
                assertThat(button.width).isEqualTo(
                    meaningGroup.width - meaningGroup.paddingLeft - meaningGroup.paddingRight -
                        params.leftMargin - params.rightMargin,
                )
                assertThat(button.measuredHeight >= dp(activity, 48)).isTrue()
            }
        }

        onView(withId(R.id.study_meaning_0)).perform(click())
        scenario.onFragment { fragment ->
            val activity = fragment.requireActivity()
            val selected = activity.findViewById<Button>(R.id.study_meaning_0)
            assertThat(selected.isSelected).isTrue()
            assertThat(ViewCompat.getStateDescription(selected))
                .isEqualTo(activity.getString(R.string.study_state_selected))
        }

        onView(withId(R.id.study_pos_0)).perform(click())
        awaitDisplayed(R.id.study_continue)
    }

    @Test fun phraseQuizHidesPartOfSpeechBeforeAndAfterAnswer() {
        runBlocking { seed(sampleWord().copy(partOfSpeech = "phrase")) }
        launchStudy()
        awaitDisplayed(R.id.study_assessment_fuzzy)
        onView(withId(R.id.study_assessment_fuzzy)).perform(click())
        awaitDisplayed(R.id.study_meaning_group)

        scenario.onFragment { fragment ->
            val activity = fragment.requireActivity()
            assertThat(activity.findViewById<LinearLayout>(R.id.study_pos_group).visibility)
                .isEqualTo(android.view.View.GONE)
            assertThat(activity.findViewById<Button>(R.id.study_meaning_0).isEnabled).isTrue()
        }

        onView(withId(R.id.study_meaning_0)).perform(click())
        awaitDisplayed(R.id.study_continue)
        scenario.onFragment { fragment ->
            val activity = fragment.requireActivity()
            assertThat(activity.findViewById<TextView>(R.id.study_part_of_speech).visibility)
                .isEqualTo(android.view.View.GONE)
            assertThat(activity.findViewById<TextView>(R.id.study_pos_verdict).visibility)
                .isEqualTo(android.view.View.GONE)
        }
    }

    @Test fun longPromptStillAutosizesToAtLeast40sp() {
        runBlocking { seed(sampleWord(side1 = "pneumonoultramicroscopicsilicovolcanoconiosis")) }
        launchStudy()
        awaitDisplayed(R.id.study_prompt)
        onView(withId(R.id.study_prompt)).check { view, noViewFound ->
            assertThat(noViewFound).isNull()
            val prompt = view as TextView
            assertThat(prompt.text.toString())
                .isEqualTo("pneumonoultramicroscopicsilicovolcanoconiosis")
            // 0.5f absorbs float rounding in the px<->sp round trip.
            val minimumPx = 40f * prompt.resources.displayMetrics.scaledDensity - 0.5f
            assertThat(prompt.textSize).isAtLeast(minimumPx)
        }
    }

    private lateinit var scenario: FragmentScenario<StudyFragment>

    private fun launchStudy(): FragmentScenario<StudyFragment> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val settings = SettingsRepository(context)
        val study = StudyRepository(database, clock, settings = settings)
        scenario = FragmentScenario.launchInContainer(
            StudyFragment::class.java,
            null,
            R.style.Theme_Enki,
            object : FragmentFactory() {
                override fun instantiate(classLoader: ClassLoader, className: String) =
                    StudyFragment().apply {
                        viewModelFactory = EnkiViewModelFactory(study, settings, HistoryRepository(database))
                    }
            },
        )
        return scenario
    }

    private suspend fun seed(word: ValidatedWordRow) {
        WordRepository(database).upsert(listOf(word))
    }

    private fun sampleWord(side1: String = "side1") = ValidatedWordRow(
        side1 = side1,
        side2 = "side2",
        partOfSpeech = "n.",
        examples = listOf("example1", "example2", "example3"),
        side1Distractors = listOf("s1b", "s1c", "s1d"),
        side2Distractors = listOf("s2b", "s2c", "s2d"),
    )

    private fun buttons(activity: androidx.fragment.app.FragmentActivity, vararg ids: Int): List<Button> =
        ids.map { activity.findViewById(it) }

    private fun dp(activity: androidx.fragment.app.FragmentActivity, value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()

    /** Coroutines and Room settle off the main thread, so poll instead of assuming. */
    private fun awaitDisplayed(id: Int) {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            try {
                onView(withId(id)).check(matches(isDisplayed()))
                return
            } catch (_: Throwable) { // Espresso failures are AssertionError, not Exception
                Thread.sleep(100)
            }
        }
        throw AssertionError("view $id never displayed")
    }
}
