package com.enki.app.study

/** Stable word-by-word rounds keep a word's two directions apart whenever another word exists. */
class SessionCardOrder {
    fun order(cards: List<CardCandidate>): List<CardCandidate> {
        if (cards.size < 3) return cards
        val cardsByWord = cards.groupBy(CardCandidate::wordEntryId)
        val rounds = cardsByWord.values.maxOf { it.size }
        return buildList(cards.size) {
            for (round in 0 until rounds) {
                cardsByWord.values.forEach { wordCards ->
                    if (round < wordCards.size) add(wordCards[round])
                }
            }
        }
    }
}
