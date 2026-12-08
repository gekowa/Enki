package com.enki.app.study

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant

class SessionCardOrderTest {
    private val order = SessionCardOrder()

    @Test fun separatesBothDirectionsAcrossStableWordRounds() {
        val cards = listOf(
            candidate(1, 10),
            candidate(2, 10),
            candidate(3, 20),
            candidate(4, 20),
            candidate(5, 30),
            candidate(6, 30),
        )

        assertThat(order.order(cards).map { it.id })
            .containsExactly(1L, 3L, 5L, 2L, 4L, 6L)
            .inOrder()
    }

    @Test fun alreadySeparatedCardsKeepTheirOrder() {
        val cards = listOf(
            candidate(1, 10),
            candidate(2, 20),
            candidate(3, 10),
            candidate(4, 20),
        )

        assertThat(order.order(cards)).isEqualTo(cards)
    }

    @Test fun singleCardSeparatesLastWordsDirections() {
        val cards = listOf(
            candidate(1, 10),
            candidate(2, 20),
            candidate(3, 20),
        )

        assertThat(order.order(cards).map { it.id })
            .containsExactly(2L, 1L, 3L)
            .inOrder()
    }

    @Test fun singleWordPairKeepsDeterministicOrder() {
        val cards = listOf(candidate(1, 10), candidate(2, 10))

        assertThat(order.order(cards)).isEqualTo(cards)
    }

    @Test fun emptyAndSingleCardInputsRemainUnchanged() {
        assertThat(order.order(emptyList())).isEmpty()
        val single = listOf(candidate(1, 10))
        assertThat(order.order(single)).isEqualTo(single)
    }

    private fun candidate(id: Long, wordEntryId: Long) =
        CardCandidate(id, wordEntryId, Instant.EPOCH)
}
