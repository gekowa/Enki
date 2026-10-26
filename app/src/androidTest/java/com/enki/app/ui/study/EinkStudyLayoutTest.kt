package com.enki.app.ui.study

import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.view.View
import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.AndroidJUnit4
import com.enki.app.EnkiApplication
import com.enki.app.MainActivity
import com.enki.app.R
import com.enki.app.data.ValidatedWordRow
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EinkStudyLayoutTest {
    private lateinit var application: EnkiApplication

    @Before fun setUp() {
        runBlocking {
            application = InstrumentationRegistry.getInstrumentation()
                .targetContext.applicationContext as EnkiApplication
            application.appContainer.database.clearAllTables()
            application.appContainer.wordRepository.upsert(
                listOf(
                    ValidatedWordRow(
                        side1 = "apple",
                        side2 = "苹果",
                        partOfSpeech = "n.",
                        examples = listOf("example one", "example two", "example three"),
                        side1Distractors = listOf("pear", "peach", "grape"),
                        side2Distractors = listOf("梨", "桃", "葡萄"),
                    ),
                ),
            )
        }
    }
    @After fun tearDown() {
        runBlocking { application.appContainer.database.clearAllTables() }
    }

    @Test fun assessmentButtonsStayInsideVisibleActivityContent() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitDisplayed(R.id.home_start)
            onView(withId(R.id.home_start)).perform(click())
            awaitDisplayed(R.id.study_assessment_unknown)

            scenario.onActivity { activity ->
                val row = activity.findViewById<View>(R.id.study_assessment_row)
                val rowLocation = IntArray(2).also(row::getLocationOnScreen)
                val navigationBarBottom = requireNotNull(
                    ViewCompat.getRootWindowInsets(activity.window.decorView),
                ).getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
                val navigationBarHeightId = activity.resources.getIdentifier(
                    "navigation_bar_height",
                    "dimen",
                    "android",
                )
                val fallbackNavigationBarBottom = if (navigationBarHeightId == 0) {
                    0
                } else {
                    activity.resources.getDimensionPixelSize(navigationBarHeightId)
                }
                val safeBottom = activity.window.decorView.height -
                    maxOf(navigationBarBottom, fallbackNavigationBarBottom)
                val rowBottom = rowLocation[1] + row.height
                val minimumHeight = (48 * activity.resources.displayMetrics.density).toInt()

                assertThat(row.height).isAtLeast(minimumHeight)
                assertThat(rowBottom).isAtMost(safeBottom)
                listOf(
                    R.id.study_assessment_unknown,
                    R.id.study_assessment_fuzzy,
                    R.id.study_assessment_known,
                ).forEach { id ->
                    assertThat(activity.findViewById<Button>(id).height).isAtLeast(minimumHeight)
                }
            }
        }
    }

    private fun awaitDisplayed(id: Int) {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            try {
                onView(withId(id)).check(matches(isDisplayed()))
                return
            } catch (_: Throwable) {
                Thread.sleep(100)
            }
        }
        throw AssertionError("view $id never displayed")
    }
}
