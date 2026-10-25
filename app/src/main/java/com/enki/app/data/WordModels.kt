package com.enki.app.data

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
