package com.enki.app.study

import com.enki.app.importing.CsvColumns
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant

class DailyPlannerTest {
    private val planner = DailyPlanner()

    @Test fun dueCardsComeBeforeFreshCards() {
        val result = planner.plan(due = cards(1), fresh = cards(2, 3), target = 2)
        assertThat(result.planned.map { it.id }).containsExactly(1L, 2L).inOrder()
        assertThat(result.extraDue).isEmpty()
    }

    @Test fun freshCardsFillRemainingTarget() {
        val result = planner.plan(due = cards(1), fresh = cards(2, 3), target = 3)
        assertThat(result.planned.map { it.id }).containsExactly(1L, 2L, 3L).inOrder()
    }

    @Test fun dueOverflowBecomesExtraPractice() {
        val result = planner.plan(due = cards(1, 2, 3), fresh = cards(4, 5), target = 2)
        assertThat(result.planned.map { it.id }).containsExactly(1L, 2L).inOrder()
        assertThat(result.extraDue.map { it.id }).containsExactly(3L)
    }

    @Test fun dueCardsSortByDueAtThenId() {
        val result = planner.plan(
            due = listOf(candidate(3, 20), candidate(1, 10), candidate(2, 10)),
            fresh = emptyList(),
            target = 3,
        )
        assertThat(result.planned.map { it.id }).containsExactly(1L, 2L, 3L).inOrder()
    }

    @Test fun targetLargerThanAllCardsPlansEverything() {
        val result = planner.plan(due = cards(1), fresh = cards(2), target = 10)
        assertThat(result.planned.map { it.id }).containsExactly(1L, 2L).inOrder()
        assertThat(result.extraDue).isEmpty()
    }

    @Test fun noCardsYieldEmptyPlan() {
        val result = planner.plan(due = emptyList(), fresh = emptyList(), target = 5)
        assertThat(result.planned).isEmpty()
        assertThat(result.extraDue).isEmpty()
    }

    @Test fun zeroTargetIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { planner.plan(cards(1), cards(2), target = 0) }
        assertThrows(IllegalArgumentException::class.java) { planner.plan(cards(1), cards(2), target = -1) }
    }

    @Test fun meaningOptionsAreDeterministicAndComplete() {
        val builder = OptionBuilder()
        val first = builder.meaningOptions(sessionId = 7, cardId = 3, correct = "uno", distractors = listOf("dos", "tres", "cuatro"))
        val second = builder.meaningOptions(sessionId = 7, cardId = 3, correct = "uno", distractors = listOf("dos", "tres", "cuatro"))
        assertThat(first).isEqualTo(second)
        assertThat(first).containsExactly("uno", "dos", "tres", "cuatro")
    }

    @Test fun meaningOptionsRejectAmbiguousChoices() {
        val builder = OptionBuilder()
        assertThrows(IllegalArgumentException::class.java) {
            builder.meaningOptions(1, 1, "uno", listOf("uno", "dos", " tres "))
        }
        assertThrows(IllegalArgumentException::class.java) {
            builder.meaningOptions(1, 1, "uno", listOf("dos", "tres"))
        }
    }

    @Test fun partOfSpeechOptionsDrawOnlyFromSpecSet() {
        val builder = OptionBuilder()
        val options = builder.partOfSpeechOptions(sessionId = 7, cardId = 3, correct = "n.")
        assertThat(options).hasSize(4)
        assertThat(options).contains("n.")
        assertThat(CsvColumns.PARTS_OF_SPEECH).containsAtLeastElementsIn(options)
        assertThat(options.distinct()).hasSize(4)
        assertThat(builder.partOfSpeechOptions(7, 3, "n.")).isEqualTo(options)
    }

    private fun cards(vararg ids: Long) = ids.map { candidate(it, it * 10) }

    private fun candidate(id: Long, dueAtSeconds: Long) = CardCandidate(id, id, Instant.ofEpochSecond(dueAtSeconds))
}
