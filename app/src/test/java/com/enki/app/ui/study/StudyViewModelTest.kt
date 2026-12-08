package com.enki.app.ui.study

import androidx.test.core.app.ApplicationProvider
import com.enki.app.data.StudyRepository
import com.enki.app.data.ValidatedWordRow
import com.enki.app.data.WordRepository
import com.enki.app.data.db.EnkiDatabase
import com.enki.app.data.db.SessionKind
import com.enki.app.settings.SettingsRepository
import com.enki.app.study.ReviewAnswer
import com.enki.app.study.SelfAssessment
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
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
class StudyViewModelTest {
    private lateinit var database: EnkiDatabase
    private lateinit var repository: StudyRepository
    private val now = Instant.ofEpochMilli(1_769_472_000_000L)
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val today = LocalDate.now(clock)

    @OptIn(ExperimentalCoroutinesApi::class)
    @Before fun setUp() {
        database = EnkiDatabase.inMemory(ApplicationProvider.getApplicationContext())
        repository = StudyRepository(
            database,
            clock,
            settings = SettingsRepository(ApplicationProvider.getApplicationContext()),
        )
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @After fun tearDown() {
        Dispatchers.resetMain()
        database.close()
    }

    @Test fun unknownSkipsQuizAndShowsFeedbackDirectly() = runBlocking {
        seedWords(2)
        val viewModel = StudyViewModel(repository, StudyMode.PLANNED, clock)
        val observed = mutableListOf<StudyUiState>()
        val recorder = viewModel.recordStates(observed)
        val prompt = viewModel.awaitUntil { it is StudyUiState.Prompt } as StudyUiState.Prompt
        assertThat(prompt.prompt).isEqualTo("side1-1")
        assertThat(prompt.progress).isEqualTo("1/4")

        viewModel.onSelfAssessed(SelfAssessment.UNKNOWN)

        val feedback = viewModel.awaitUntil { it is StudyUiState.Feedback } as StudyUiState.Feedback
        assertThat(feedback.answer).isEqualTo("side2-1")
        assertThat(feedback.partOfSpeech).isEqualTo("n.")
        assertThat(feedback.examples).containsExactly("example1-1", "example2-1", "example3-1").inOrder()
        assertThat(feedback.partOfSpeechCorrect).isNull()
        assertThat(feedback.meaningCorrect).isNull()
        recorder.cancel()
        assertThat(observed.none { it is StudyUiState.Quiz }).isTrue()
    }

    @Test fun partOfSpeechThenMeaningSubmitsOnce() = runBlocking {
        seedWords(2)
        val viewModel = StudyViewModel(repository, StudyMode.PLANNED, clock)
        val prompt = viewModel.awaitUntil { it is StudyUiState.Prompt } as StudyUiState.Prompt
        val frozen = database.studyDao().item(prompt.itemId)

        viewModel.onSelfAssessed(SelfAssessment.FUZZY)

        val quiz = viewModel.awaitUntil { it is StudyUiState.Quiz } as StudyUiState.Quiz
        assertThat(quiz.itemId).isEqualTo(prompt.itemId)
        assertThat(quiz.prompt).isEqualTo(prompt.prompt)
        assertThat(quiz.assessment).isEqualTo(SelfAssessment.FUZZY)
        assertThat(quiz.partOfSpeechOptions).isEqualTo(frozen.partOfSpeechOptions)
        assertThat(quiz.meaningOptions).isEqualTo(frozen.meaningOptions)
        assertThat(quiz.selectedPartOfSpeech).isNull()
        assertThat(quiz.selectedMeaning).isNull()

        val wrongPos = quiz.partOfSpeechOptions.first { it != frozen.partOfSpeech }
        viewModel.onPartOfSpeechSelected(wrongPos)
        val selected = viewModel.awaitUntil {
            it is StudyUiState.Quiz && it.selectedPartOfSpeech != null
        } as StudyUiState.Quiz
        assertThat(selected.selectedPartOfSpeech).isEqualTo(wrongPos)
        assertThat(database.studyDao().logsForCard(frozen.cardId)).isEmpty()

        val wrongMeaning = quiz.meaningOptions.first { it != frozen.answer }
        viewModel.onMeaningSelected(wrongMeaning)
        val feedback = viewModel.awaitUntil { it is StudyUiState.Feedback } as StudyUiState.Feedback
        assertThat(feedback.partOfSpeechCorrect).isFalse()
        assertThat(feedback.meaningCorrect).isFalse()

        viewModel.onMeaningSelected(quiz.meaningOptions.first())

        val answered = database.studyDao().item(prompt.itemId)
        assertThat(answered.completedAt).isNotNull()
        assertThat(answered.firstScore).isEqualTo(0)
        assertThat(database.studyDao().logsForCard(frozen.cardId)).hasSize(1)
    }

    @Test fun meaningCanBeSelectedAndChangedBeforePartOfSpeech() = runBlocking {
        seedWords(2)
        val viewModel = StudyViewModel(repository, StudyMode.PLANNED, clock)
        val prompt = viewModel.awaitUntil { it is StudyUiState.Prompt } as StudyUiState.Prompt
        val frozen = database.studyDao().item(prompt.itemId)
        viewModel.onSelfAssessed(SelfAssessment.KNOWN)
        val quiz = viewModel.awaitUntil { it is StudyUiState.Quiz } as StudyUiState.Quiz

        val wrongMeaning = quiz.meaningOptions.first { it != frozen.answer }
        viewModel.onMeaningSelected(wrongMeaning)
        var selected = viewModel.awaitUntil {
            it is StudyUiState.Quiz && it.selectedMeaning == wrongMeaning
        } as StudyUiState.Quiz
        assertThat(selected.selectedPartOfSpeech).isNull()
        assertThat(database.studyDao().logsForCard(frozen.cardId)).isEmpty()

        viewModel.onMeaningSelected(frozen.answer)
        selected = viewModel.awaitUntil {
            it is StudyUiState.Quiz && it.selectedMeaning == frozen.answer
        } as StudyUiState.Quiz
        assertThat(selected.selectedMeaning).isEqualTo(frozen.answer)
        assertThat(database.studyDao().logsForCard(frozen.cardId)).isEmpty()

        val wrongPos = quiz.partOfSpeechOptions.first { it != frozen.partOfSpeech }
        viewModel.onPartOfSpeechSelected(wrongPos)
        val feedback = viewModel.awaitUntil { it is StudyUiState.Feedback } as StudyUiState.Feedback
        assertThat(feedback.partOfSpeechCorrect).isFalse()
        assertThat(feedback.meaningCorrect).isTrue()

        viewModel.onPartOfSpeechSelected(frozen.partOfSpeech)
        assertThat(database.studyDao().logsForCard(frozen.cardId)).hasSize(1)
        assertThat(database.studyDao().item(prompt.itemId).firstScore).isEqualTo(0)
    }

    @Test fun phraseMeaningSelectionSubmitsWithoutPartOfSpeech() = runBlocking {
        WordRepository(database).upsert(listOf(sampleWord(1).copy(partOfSpeech = "phrase")))
        val viewModel = StudyViewModel(repository, StudyMode.PLANNED, clock)
        val prompt = viewModel.awaitUntil { it is StudyUiState.Prompt } as StudyUiState.Prompt
        val frozen = database.studyDao().item(prompt.itemId)
        viewModel.onSelfAssessed(SelfAssessment.KNOWN)
        val quiz = viewModel.awaitUntil { it is StudyUiState.Quiz } as StudyUiState.Quiz
        assertThat(quiz.partOfSpeechRequired).isFalse()

        viewModel.onMeaningSelected(quiz.meaningOptions.first { it == frozen.answer })

        val feedback = viewModel.awaitUntil { it is StudyUiState.Feedback } as StudyUiState.Feedback
        assertThat(feedback.partOfSpeechRequired).isFalse()
        assertThat(feedback.partOfSpeechCorrect).isNull()
        assertThat(feedback.meaningCorrect).isTrue()
        val log = database.studyDao().logsForCard(frozen.cardId).single()
        assertThat(log.partOfSpeechCorrect).isNull()
        assertThat(log.meaningCorrect).isTrue()
        assertThat(database.studyDao().item(prompt.itemId).firstScore).isEqualTo(1)

        viewModel.onMeaningSelected(quiz.meaningOptions.first())
        assertThat(database.studyDao().logsForCard(frozen.cardId)).hasSize(1)
    }

    @Test fun feedbackContinuesToNextPromptThenCompletes() = runBlocking {
        seedWords(2)
        val viewModel = StudyViewModel(repository, StudyMode.PLANNED, clock)
        viewModel.awaitUntil { it is StudyUiState.Prompt }

        viewModel.onSelfAssessed(SelfAssessment.KNOWN)
        val quiz = viewModel.awaitUntil { it is StudyUiState.Quiz } as StudyUiState.Quiz
        viewModel.onPartOfSpeechSelected(quiz.partOfSpeechOptions.first { it == "n." })
        viewModel.onMeaningSelected(quiz.meaningOptions.first { it == "side2-1" })
        val feedback = viewModel.awaitUntil { it is StudyUiState.Feedback } as StudyUiState.Feedback
        assertThat(feedback.partOfSpeechCorrect).isTrue()
        assertThat(feedback.meaningCorrect).isTrue()
        viewModel.onContinue()

        val second = viewModel.awaitUntil { it is StudyUiState.Prompt } as StudyUiState.Prompt
        assertThat(second.prompt).isEqualTo("side1-2")
        assertThat(second.progress).isEqualTo("2/4")

        // The remaining three frozen cards drain via the UNKNOWN shortcut.
        repeat(3) {
            viewModel.awaitUntil { it is StudyUiState.Prompt }
            viewModel.onSelfAssessed(SelfAssessment.UNKNOWN)
            viewModel.awaitUntil { it is StudyUiState.Feedback }
            viewModel.onContinue()
        }
        assertThat(viewModel.awaitUntil { it == StudyUiState.Complete }).isEqualTo(StudyUiState.Complete)
    }

    @Test fun processRecreationReloadsSameItemAndFrozenOptions() = runBlocking {
        seedWords(2)
        val first = StudyViewModel(repository, StudyMode.PLANNED, clock)
        val prompt = first.awaitUntil { it is StudyUiState.Prompt } as StudyUiState.Prompt
        first.onSelfAssessed(SelfAssessment.FUZZY)
        val quiz = first.awaitUntil { it is StudyUiState.Quiz } as StudyUiState.Quiz

        val recreated = StudyViewModel(repository, StudyMode.PLANNED, clock)
        val reloaded = recreated.awaitUntil { it is StudyUiState.Prompt } as StudyUiState.Prompt
        assertThat(reloaded.itemId).isEqualTo(prompt.itemId)
        assertThat(reloaded.prompt).isEqualTo(prompt.prompt)
        assertThat(reloaded.progress).isEqualTo(prompt.progress)

        recreated.onSelfAssessed(SelfAssessment.FUZZY)
        val reloadedQuiz = recreated.awaitUntil { it is StudyUiState.Quiz } as StudyUiState.Quiz
        assertThat(reloadedQuiz.partOfSpeechOptions).isEqualTo(quiz.partOfSpeechOptions)
        assertThat(reloadedQuiz.meaningOptions).isEqualTo(quiz.meaningOptions)
    }

    @Test fun extraModeCompletesWithoutScoreSettlement() = runBlocking {
        seedWords(2)
        val planned = repository.openOrCreateSession(today, target = 1, now = now)
        val plannedItem = (planned as com.enki.app.data.OpenSessionResult.Opened).items.single()
        makeDue(cardIdFor(wordIndex = 2))

        val viewModel = StudyViewModel(repository, StudyMode.EXTRA, clock)
        val prompt = viewModel.awaitUntil { it is StudyUiState.Prompt } as StudyUiState.Prompt
        val extraSession = database.studyDao().sessionFor(today.toString(), SessionKind.EXTRA)!!

        viewModel.onSelfAssessed(SelfAssessment.KNOWN)
        val quiz = viewModel.awaitUntil { it is StudyUiState.Quiz } as StudyUiState.Quiz
        val frozen = database.studyDao().item(prompt.itemId)
        viewModel.onPartOfSpeechSelected(quiz.partOfSpeechOptions.first { it == frozen.partOfSpeech })
        viewModel.onMeaningSelected(quiz.meaningOptions.first { it == frozen.answer })
        viewModel.awaitUntil { it is StudyUiState.Feedback }

        viewModel.onContinue()
        assertThat(viewModel.awaitUntil { it == StudyUiState.Complete }).isEqualTo(StudyUiState.Complete)

        // Only submitExtraAnswer can complete an extra item while leaving firstScore null.
        val extraItem = database.studyDao().item(prompt.itemId)
        assertThat(extraItem.completedAt).isNotNull()
        assertThat(extraItem.firstScore).isNull()
        val log = database.studyDao().logsForCard(extraItem.cardId).single()
        assertThat(log.sessionId).isEqualTo(extraSession.id)
        assertThat(database.studyDao().item(plannedItem.id).completedAt).isNull()
        assertThat(database.historyDao().byDate(today.toString())).isNull()
    }

    @Test fun alreadyAnsweredItemReloadsAndAdvancesWithoutDoubleLog() = runBlocking {
        seedWords(2)
        val viewModel = StudyViewModel(repository, StudyMode.PLANNED, clock)
        val prompt = viewModel.awaitUntil { it is StudyUiState.Prompt } as StudyUiState.Prompt

        // Race: the item was already answered elsewhere (e.g. a retry from a previous process).
        repository.submitFirstAttempt(
            prompt.itemId,
            ReviewAnswer(SelfAssessment.KNOWN, partOfSpeechCorrect = true, meaningCorrect = true),
        )

        viewModel.onSelfAssessed(SelfAssessment.UNKNOWN)

        val next = viewModel.awaitUntil { it is StudyUiState.Prompt && it.itemId != prompt.itemId }
            as StudyUiState.Prompt
        assertThat(next.progress).isEqualTo("2/4")
        assertThat(database.studyDao().logsForCard(database.studyDao().item(prompt.itemId).cardId)).hasSize(1)
    }

    @Test fun emptyLibraryCompletesImmediately() = runBlocking {
        val viewModel = StudyViewModel(repository, StudyMode.PLANNED, clock)
        assertThat(viewModel.awaitUntil { it == StudyUiState.Complete }).isEqualTo(StudyUiState.Complete)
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

    /** Gives word N's forward card a full due memory state so it enters the extra session. */
    private suspend fun makeDue(cardIdFor: Long) {
        val card = database.studyDao().card(cardIdFor)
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

    private fun StudyViewModel.recordStates(sink: MutableList<StudyUiState>): Job =
        CoroutineScope(Dispatchers.Unconfined).launch { uiState.toList(sink) }

    private fun StudyViewModel.awaitUntil(predicate: (StudyUiState) -> Boolean): StudyUiState {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            val state = uiState.value
            if (predicate(state)) return state
            Thread.sleep(10)
        }
        error("state never reached; last=${uiState.value}")
    }
}
