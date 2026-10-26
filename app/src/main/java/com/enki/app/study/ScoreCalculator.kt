package com.enki.app.study

/** Percentage cut-offs for 2–5 stars. Immutable once settled; validation happens at construction. */
data class StarThresholds(val two: Int, val three: Int, val four: Int, val five: Int) {
    init { require(0 <= two && two < three && three < four && four < five && five <= 100) }
}

/** Integer-floor scoring: the persisted correct/planned counts keep the exact fraction for display. */
class ScoreCalculator(private val thresholds: StarThresholds) {
    fun percentage(correct: Int, planned: Int): Int {
        require(planned > 0 && correct in 0..planned)
        return correct * 100 / planned
    }

    fun stars(percentage: Int): Int = when {
        percentage >= thresholds.five -> 5
        percentage >= thresholds.four -> 4
        percentage >= thresholds.three -> 3
        percentage >= thresholds.two -> 2
        else -> 1
    }
}
