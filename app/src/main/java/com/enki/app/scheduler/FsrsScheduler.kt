package com.enki.app.scheduler

import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round

class FsrsScheduler(
    private val desiredRetention: Double = 0.90,
    private val maximumIntervalDays: Int = 36_500,
    private val weights: DoubleArray = DEFAULT_WEIGHTS,
) {
    init {
        require(desiredRetention in 0.70..0.99)
        require(weights.size == 21)
    }

    fun schedule(previous: FsrsCardState?, rating: FsrsRating, reviewedAt: Instant): ScheduleResult {
        val grade = rating.grade
        val elapsedDays = previous?.let {
            Duration.between(it.lastReviewAt, reviewedAt).toDays().coerceAtLeast(0).toDouble()
        } ?: 0.0
        val next = when {
            previous == null -> MemoryState(max(0.001, weights[grade - 1]), initialDifficulty(grade))
            elapsedDays == 0.0 -> MemoryState(
                sameDayStability(previous.memory.stability, grade),
                nextDifficulty(previous.memory.difficulty, grade),
            )
            else -> {
                val oldDifficulty = previous.memory.difficulty
                val retrievability = retrievability(elapsedDays, previous.memory.stability)
                val stability = if (rating == FsrsRating.AGAIN) {
                    forgettingStability(oldDifficulty, previous.memory.stability, retrievability)
                } else {
                    recallStability(oldDifficulty, previous.memory.stability, retrievability, rating)
                }
                MemoryState(
                    max(0.001, stability),
                    nextDifficulty(oldDifficulty, grade),
                )
            }
        }
        val interval = if (rating == FsrsRating.AGAIN) 0 else nextInterval(next.stability)
        val due = if (rating == FsrsRating.AGAIN) reviewedAt.plus(10, ChronoUnit.MINUTES)
                  else reviewedAt.plus(interval.toLong(), ChronoUnit.DAYS)
        return ScheduleResult(next, interval, due, reviewedAt)
    }

    private fun initialDifficultyRaw(grade: Int) =
        weights[4] - exp(weights[5] * (grade - 1)) + 1

    private fun initialDifficulty(grade: Int) =
        initialDifficultyRaw(grade).coerceIn(1.0, 10.0)

    private fun nextDifficulty(difficulty: Double, grade: Int): Double {
        val delta = -weights[6] * (grade - 3)
        val damped = difficulty + delta * (10 - difficulty) / 9
        return (weights[7] * initialDifficultyRaw(4) + (1 - weights[7]) * damped).coerceIn(1.0, 10.0)
    }

    private fun sameDayStability(stability: Double, grade: Int): Double {
        val increase = exp(weights[17] * (grade - 3 + weights[18])) * stability.pow(-weights[19])
        return max(0.001, stability * if (grade >= 2) max(1.0, increase) else increase)
    }

    private fun retrievability(elapsedDays: Double, stability: Double): Double {
        val factor = 0.9.pow(-1 / weights[20]) - 1
        return (1 + factor * elapsedDays / stability).pow(-weights[20])
    }

    private fun recallStability(difficulty: Double, stability: Double, retrievability: Double, rating: FsrsRating): Double {
        val hardPenalty = if (rating == FsrsRating.HARD) weights[15] else 1.0
        val easyBonus = if (rating == FsrsRating.EASY) weights[16] else 1.0
        return stability * (exp(weights[8]) * (11 - difficulty) * stability.pow(-weights[9]) *
            (exp(weights[10] * (1 - retrievability)) - 1) * hardPenalty * easyBonus + 1)
    }

    private fun forgettingStability(difficulty: Double, stability: Double, retrievability: Double): Double {
        val longTerm = weights[11] * difficulty.pow(-weights[12]) *
            ((stability + 1).pow(weights[13]) - 1) * exp(weights[14] * (1 - retrievability))
        val shortTerm = stability / exp(weights[17] * weights[18])
        return min(longTerm, shortTerm)
    }

    private fun nextInterval(stability: Double): Int {
        val factor = 0.9.pow(-1 / weights[20]) - 1
        val days = stability / factor * (desiredRetention.pow(-1 / weights[20]) - 1)
        return round(days).toInt().coerceIn(1, maximumIntervalDays)
    }

    companion object {
        val DEFAULT_WEIGHTS = doubleArrayOf(
            0.212, 1.2931, 2.3065, 8.2956, 6.4133, 0.8334, 3.0194,
            0.001, 1.8722, 0.1666, 0.796, 1.4835, 0.0614, 0.2629,
            1.6483, 0.6014, 1.8729, 0.5425, 0.0912, 0.0658, 0.1542,
        )
        const val ALGORITHM_VERSION = "FSRS-6"
        const val PARAMETER_VERSION = "FSRS-6-default-2024-11-09"
    }
}
