package com.enki.app.scheduler

import com.google.common.truth.Truth.assertThat
import java.time.Instant
import java.time.temporal.ChronoUnit
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

class FsrsSchedulerTest {
    private val scheduler = FsrsScheduler()
    private val now = Instant.parse("2026-10-25T12:00:00Z")

    @Test fun newGoodUsesDefaultInitialState() {
        val result = scheduler.schedule(null, FsrsRating.GOOD, now)
        assertThat(result.state.stability).isWithin(1e-6).of(2.3065)
        assertThat(result.state.difficulty).isWithin(1e-6).of(2.118103970459015)
        assertThat(result.intervalDays).isEqualTo(2)
        assertThat(result.dueAt).isEqualTo(now.plus(2, ChronoUnit.DAYS))
    }

    @Test fun againUsesTenMinuteRelearningStep() {
        val previous = FsrsCardState(MemoryState(2.3065, 2.118103970459015), now.minus(2, ChronoUnit.DAYS))
        val result = scheduler.schedule(previous, FsrsRating.AGAIN, now)
        assertThat(result.state.stability).isWithin(1e-6).of(0.6075801062519337)
        assertThat(result.state.difficulty).isWithin(1e-6).of(7.3945027412797177)
        assertThat(result.intervalDays).isEqualTo(0)
        assertThat(result.dueAt).isEqualTo(now.plus(10, ChronoUnit.MINUTES))
    }

    @Test fun goodAfterTwoDaysProducesElevenDayInterval() {
        val previous = FsrsCardState(MemoryState(2.3065, 2.118103970459015), now.minus(2, ChronoUnit.DAYS))
        val result = scheduler.schedule(previous, FsrsRating.GOOD, now)
        assertThat(result.state.stability).isWithin(1e-6).of(10.964332335820703)
        assertThat(result.state.difficulty).isWithin(1e-6).of(2.1112142357853942)
        assertThat(result.intervalDays).isEqualTo(11)
    }
}

/** Reads fsrs6-default-fixtures.csv so formula refactors stay tied to independent expected outputs. */
@RunWith(Parameterized::class)
class FsrsDefaultFixturesTest(
    private val caseName: String,
    private val previous: FsrsCardState?,
    private val rating: FsrsRating,
    private val expectedStability: Double,
    private val expectedDifficulty: Double,
    private val expectedIntervalDays: Int,
) {
    @Test fun matchesReferenceOutputs() {
        val result = FsrsScheduler().schedule(previous, rating, reviewedAt)
        assertThat(result.state.stability).isWithin(1e-6).of(expectedStability)
        assertThat(result.state.difficulty).isWithin(1e-6).of(expectedDifficulty)
        assertThat(result.intervalDays).isEqualTo(expectedIntervalDays)
    }
    companion object {
        private val reviewedAt = Instant.parse("2026-10-25T12:00:00Z")

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun rows(): List<Array<Any?>> =
            FsrsDefaultFixturesTest::class.java.getResourceAsStream("/fsrs6-default-fixtures.csv")!!.bufferedReader().readLines()
                .filter { it.isNotBlank() && !it.startsWith("case,") }
                .map { line -> line.split(",") }
                .map { f ->
                    val previous = if (f[1].isBlank()) null else FsrsCardState(
                        MemoryState(f[1].toDouble(), f[2].toDouble()),
                        reviewedAt.minus(f[3].toLong(), ChronoUnit.DAYS),
                    )
                    arrayOf<Any?>(f[0], previous, FsrsRating.valueOf(f[4]), f[5].toDouble(), f[6].toDouble(), f[7].toInt())
                }
    }
}
