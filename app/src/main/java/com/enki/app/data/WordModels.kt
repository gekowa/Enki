package com.enki.app.data

import java.text.Normalizer

enum class Direction { SIDE_1_TO_SIDE_2, SIDE_2_TO_SIDE_1 }

data class ValidatedWordRow(
    val side1: String,
    val side2: String,
    val partOfSpeech: String,
    val examples: List<String>,
    val side1Distractors: List<String>,
    val side2Distractors: List<String>,
)

data class ImportSummary(
    val added: Int,
    val updated: Int,
    val unchanged: Int,
    val cardsCreated: Int,
)

/** Length-prefixed concatenation of NFC-normalized parts: no separator can ever collide. */
fun naturalWordKey(side1: String, side2: String, partOfSpeech: String): String {
    val a = Normalizer.normalize(side1.trim(), Normalizer.Form.NFC)
    val b = Normalizer.normalize(side2.trim(), Normalizer.Form.NFC)
    val c = Normalizer.normalize(partOfSpeech.trim(), Normalizer.Form.NFC)
    return "${a.length}:${b.length}:${c.length}:$a$b$c"
}
