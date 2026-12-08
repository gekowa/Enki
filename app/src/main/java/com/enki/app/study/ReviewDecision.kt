package com.enki.app.study

import com.enki.app.scheduler.FsrsRating

enum class SelfAssessment { UNKNOWN, FUZZY, KNOWN }

data class ReviewAnswer(
    val assessment: SelfAssessment,
    val partOfSpeechCorrect: Boolean?,
    val meaningCorrect: Boolean?,
    val partOfSpeechRequired: Boolean = true,
)

data class ReviewDecision(val rating: FsrsRating, val firstScore: Int)

fun ReviewAnswer.toDecision(): ReviewDecision = when (assessment) {
    SelfAssessment.UNKNOWN -> {
        require(partOfSpeechCorrect == null && meaningCorrect == null)
        ReviewDecision(FsrsRating.AGAIN, 0)
    }
    SelfAssessment.FUZZY, SelfAssessment.KNOWN -> {
        require(meaningCorrect != null)
        require((partOfSpeechCorrect != null) == partOfSpeechRequired)
        val correct = meaningCorrect == true &&
            (!partOfSpeechRequired || partOfSpeechCorrect == true)
        if (!correct) ReviewDecision(FsrsRating.AGAIN, 0)
        else ReviewDecision(
            if (assessment == SelfAssessment.FUZZY) FsrsRating.HARD else FsrsRating.GOOD,
            1,
        )
    }
}
