package com.enki.app.study

import com.enki.app.scheduler.FsrsRating

enum class SelfAssessment { UNKNOWN, FUZZY, KNOWN }

data class ReviewAnswer(
    val assessment: SelfAssessment,
    val partOfSpeechCorrect: Boolean?,
    val meaningCorrect: Boolean?,
)

data class ReviewDecision(val rating: FsrsRating, val firstScore: Int)

fun ReviewAnswer.toDecision(): ReviewDecision = when (assessment) {
    SelfAssessment.UNKNOWN -> {
        require(partOfSpeechCorrect == null && meaningCorrect == null)
        ReviewDecision(FsrsRating.AGAIN, 0)
    }
    SelfAssessment.FUZZY, SelfAssessment.KNOWN -> {
        require(partOfSpeechCorrect != null && meaningCorrect != null)
        if (!partOfSpeechCorrect || !meaningCorrect) ReviewDecision(FsrsRating.AGAIN, 0)
        else ReviewDecision(
            if (assessment == SelfAssessment.FUZZY) FsrsRating.HARD else FsrsRating.GOOD,
            1,
        )
    }
}
