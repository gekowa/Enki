package com.enki.app.study

import java.time.Instant

data class CardCandidate(val id: Long, val wordEntryId: Long, val dueAt: Instant)

data class DailyPlan(val planned: List<CardCandidate>, val extraDue: List<CardCandidate>)

/** Pure daily queue rule: due cards first (earliest due, then id), fresh cards fill the target, overflow is extra practice. */
class DailyPlanner {
    fun plan(due: List<CardCandidate>, fresh: List<CardCandidate>, target: Int): DailyPlan {
        require(target > 0)
        val orderedDue = due.sortedWith(compareBy<CardCandidate> { it.dueAt }.thenBy { it.id })
        val plannedDue = orderedDue.take(target)
        val freshNeeded = target - plannedDue.size
        return DailyPlan(plannedDue + fresh.take(freshNeeded), orderedDue.drop(target))
    }
}
