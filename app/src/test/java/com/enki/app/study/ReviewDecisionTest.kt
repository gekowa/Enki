package com.enki.app.study

import com.enki.app.scheduler.FsrsRating
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class ReviewDecisionTest {
    @Test fun mapsEveryUserOutcome() {
        assertThat(ReviewAnswer(SelfAssessment.UNKNOWN, null, null).toDecision())
            .isEqualTo(ReviewDecision(FsrsRating.AGAIN, 0))
        assertThat(ReviewAnswer(SelfAssessment.FUZZY, true, true).toDecision())
            .isEqualTo(ReviewDecision(FsrsRating.HARD, 1))
        assertThat(ReviewAnswer(SelfAssessment.KNOWN, true, true).toDecision())
            .isEqualTo(ReviewDecision(FsrsRating.GOOD, 1))
        assertThat(ReviewAnswer(SelfAssessment.KNOWN, false, true).toDecision())
            .isEqualTo(ReviewDecision(FsrsRating.AGAIN, 0))
        assertThat(ReviewAnswer(SelfAssessment.FUZZY, true, false).toDecision())
            .isEqualTo(ReviewDecision(FsrsRating.AGAIN, 0))
    }

    @Test fun phraseDecisionsUseOnlyMeaning() {
        assertThat(
            ReviewAnswer(SelfAssessment.KNOWN, null, true, partOfSpeechRequired = false).toDecision(),
        ).isEqualTo(ReviewDecision(FsrsRating.GOOD, 1))
        assertThat(
            ReviewAnswer(SelfAssessment.FUZZY, null, false, partOfSpeechRequired = false).toDecision(),
        ).isEqualTo(ReviewDecision(FsrsRating.AGAIN, 0))
        assertThat(
            ReviewAnswer(SelfAssessment.UNKNOWN, null, null, partOfSpeechRequired = false).toDecision(),
        ).isEqualTo(ReviewDecision(FsrsRating.AGAIN, 0))

        assertThrows(IllegalArgumentException::class.java) {
            ReviewAnswer(SelfAssessment.KNOWN, true, true, partOfSpeechRequired = false).toDecision()
        }
    }

    @Test fun invalidCombinationsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ReviewAnswer(SelfAssessment.UNKNOWN, true, null).toDecision()
        }
        assertThrows(IllegalArgumentException::class.java) {
            ReviewAnswer(SelfAssessment.UNKNOWN, null, false).toDecision()
        }
        assertThrows(IllegalArgumentException::class.java) {
            ReviewAnswer(SelfAssessment.KNOWN, null, true).toDecision()
        }
        assertThrows(IllegalArgumentException::class.java) {
            ReviewAnswer(SelfAssessment.FUZZY, true, null).toDecision()
        }
    }
}
