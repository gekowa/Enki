package com.enki.app.study

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class ScoreCalculatorTest {
    private val thresholds = StarThresholds(two = 40, three = 60, four = 75, five = 90)

    @Test fun mapsExactBoundaries() {
        assertThat(ScoreCalculator(thresholds).stars(39)).isEqualTo(1)
        assertThat(ScoreCalculator(thresholds).stars(40)).isEqualTo(2)
        assertThat(ScoreCalculator(thresholds).stars(60)).isEqualTo(3)
        assertThat(ScoreCalculator(thresholds).stars(75)).isEqualTo(4)
        assertThat(ScoreCalculator(thresholds).stars(90)).isEqualTo(5)
    }

    @Test fun extremesMapToOneAndFiveStars() {
        val calculator = ScoreCalculator(thresholds)
        assertThat(calculator.stars(0)).isEqualTo(1)
        assertThat(calculator.stars(100)).isEqualTo(5)
    }

    @Test fun percentageIsIntegerFloor() {
        val calculator = ScoreCalculator(thresholds)
        assertThat(calculator.percentage(1, 3)).isEqualTo(33)
        assertThat(calculator.percentage(2, 3)).isEqualTo(66)
        assertThat(calculator.percentage(0, 3)).isEqualTo(0)
        assertThat(calculator.percentage(3, 3)).isEqualTo(100)
    }

    @Test fun zeroPlannedCardsIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ScoreCalculator(thresholds).percentage(0, 0)
        }
    }

    @Test fun correctCountOutsidePlannedRangeIsRejected() {
        val calculator = ScoreCalculator(thresholds)
        assertThrows(IllegalArgumentException::class.java) { calculator.percentage(-1, 3) }
        assertThrows(IllegalArgumentException::class.java) { calculator.percentage(4, 3) }
    }

    @Test fun thresholdsMustBeOrderedWithinZeroToHundred() {
        // Valid extremes.
        StarThresholds(two = 0, three = 1, four = 2, five = 3)
        StarThresholds(two = 37, three = 38, four = 99, five = 100)

        assertThrows(IllegalArgumentException::class.java) { StarThresholds(two = -1, three = 60, four = 75, five = 90) }
        assertThrows(IllegalArgumentException::class.java) { StarThresholds(two = 40, three = 40, four = 75, five = 90) }
        assertThrows(IllegalArgumentException::class.java) { StarThresholds(two = 40, three = 60, four = 60, five = 90) }
        assertThrows(IllegalArgumentException::class.java) { StarThresholds(two = 40, three = 60, four = 75, five = 75) }
        assertThrows(IllegalArgumentException::class.java) { StarThresholds(two = 40, three = 60, four = 75, five = 101) }
    }
}
