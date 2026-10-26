package com.enki.app.study

import com.enki.app.importing.CsvColumns
import kotlin.random.Random

/** Deterministic four-choice snapshots: same session, same card, same order — forever. */
class OptionBuilder {
    fun meaningOptions(sessionId: Long, cardId: Long, correct: String, distractors: List<String>): List<String> {
        require(distractors.size == 3)
        require((distractors + correct).map(String::trim).distinct().size == 4)
        return (distractors + correct).shuffled(Random(sessionId xor cardId))
    }

    fun partOfSpeechOptions(sessionId: Long, cardId: Long, correct: String): List<String> {
        val distractors = CsvColumns.PARTS_OF_SPEECH.filterNot { it == correct }
            .shuffled(Random(sessionId xor cardId xor 0x504F53))
            .take(3)
        return (distractors + correct).shuffled(Random(sessionId xor cardId))
    }
}
