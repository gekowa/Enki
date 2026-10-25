package com.enki.app.importing

/** Fixed column order and the built-in part-of-speech set from the CSV spec (§8.1, §8.2). */
object CsvColumns {
    const val SIDE_1 = "SIDE_1"
    const val SIDE_2 = "SIDE_2"
    const val PART_OF_SPEECH = "PART_OF_SPEECH"
    const val EXAMPLE_1 = "EXAMPLE_1"
    const val EXAMPLE_2 = "EXAMPLE_2"
    const val EXAMPLE_3 = "EXAMPLE_3"
    const val SIDE_1_OPTION_B = "SIDE_1_OPTION_B"
    const val SIDE_1_OPTION_C = "SIDE_1_OPTION_C"
    const val SIDE_1_OPTION_D = "SIDE_1_OPTION_D"
    const val SIDE_2_OPTION_B = "SIDE_2_OPTION_B"
    const val SIDE_2_OPTION_C = "SIDE_2_OPTION_C"
    const val SIDE_2_OPTION_D = "SIDE_2_OPTION_D"

    val HEADERS = listOf(
        SIDE_1, SIDE_2, PART_OF_SPEECH, EXAMPLE_1, EXAMPLE_2, EXAMPLE_3,
        SIDE_1_OPTION_B, SIDE_1_OPTION_C, SIDE_1_OPTION_D,
        SIDE_2_OPTION_B, SIDE_2_OPTION_C, SIDE_2_OPTION_D,
    )

    /** Correct answer plus its three distractors; all four must stay pairwise distinct. */
    val SIDE_1_GROUP = listOf(SIDE_1, SIDE_1_OPTION_B, SIDE_1_OPTION_C, SIDE_1_OPTION_D)
    val SIDE_2_GROUP = listOf(SIDE_2, SIDE_2_OPTION_B, SIDE_2_OPTION_C, SIDE_2_OPTION_D)

    val PARTS_OF_SPEECH = setOf(
        "n.", "v.", "adj.", "adv.", "pron.", "prep.", "conj.",
        "interj.", "num.", "det.", "aux.", "modal.", "phrase",
    )
}
