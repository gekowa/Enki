package com.enki.app.scheduler

import java.time.Instant

enum class FsrsRating(val grade: Int) { AGAIN(1), HARD(2), GOOD(3), EASY(4) }

data class MemoryState(val stability: Double, val difficulty: Double)

data class FsrsCardState(val memory: MemoryState, val lastReviewAt: Instant)

data class ScheduleResult(
    val state: MemoryState,
    val intervalDays: Int,
    val dueAt: Instant,
    val reviewedAt: Instant,
)
