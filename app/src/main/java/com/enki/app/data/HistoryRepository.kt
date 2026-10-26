package com.enki.app.data

import com.enki.app.data.db.EnkiDatabase
import java.time.LocalDate
import java.time.YearMonth

/** One history row. Null score fields mark an incomplete PLANNED day (“未完成”). */
data class DailyResultRow(
    val localDate: LocalDate,
    val correctCount: Int?,
    val plannedCount: Int?,
    val percentage: Int?,
    val stars: Int?,
)

/** Seven-day average over completed days only; the count tells how many days earned a score. */
data class SevenDaySummary(val averagePercentage: Int, val completedDays: Int)

/**
 * Read-only views over settled results. Rows always carry the local date frozen at session
 * creation, so later clock/zone changes never rewrite history.
 */
class HistoryRepository(private val database: EnkiDatabase) {
    private val historyDao = database.historyDao()

    /**
     * Completed results plus incomplete PLANNED days, newest first. Finished or unfinished EXTRA
     * sessions never produce rows, and dates with no planned session are omitted.
     */
    suspend fun month(yearMonth: YearMonth): List<DailyResultRow> {
        val from = yearMonth.atDay(1).toString()
        val to = yearMonth.atEndOfMonth().toString()
        val completed = historyDao.betweenDates(from, to).map {
            DailyResultRow(
                localDate = LocalDate.parse(it.localDate),
                correctCount = it.correctCount,
                plannedCount = it.plannedCount,
                percentage = it.percentage,
                stars = it.stars,
            )
        }
        val incomplete = historyDao.incompletePlannedSessions(from, to).map {
            DailyResultRow(localDate = LocalDate.parse(it.localDate), correctCount = null, plannedCount = null, percentage = null, stars = null)
        }
        return (completed + incomplete).sortedByDescending { it.localDate }
    }

    /** Integer-floor mean of daily percentages across completed days in `[today − 6, today]`. */
    suspend fun recentSevenDays(today: LocalDate): SevenDaySummary {
        val results = historyDao.betweenDates(today.minusDays(6).toString(), today.toString())
        if (results.isEmpty()) return SevenDaySummary(averagePercentage = 0, completedDays = 0)
        return SevenDaySummary(
            averagePercentage = results.sumOf { it.percentage } / results.size,
            completedDays = results.size,
        )
    }

    /** Newest settled result on or before [today]: what the completion screen just earned. */
    suspend fun latest(today: LocalDate): DailyResultRow? =
        historyDao.betweenDates(EARLIEST_DATE, today.toString())
            .lastOrNull()
            ?.let {
                DailyResultRow(
                    localDate = LocalDate.parse(it.localDate),
                    correctCount = it.correctCount,
                    plannedCount = it.plannedCount,
                    percentage = it.percentage,
                    stars = it.stars,
                )
            }

    private companion object {
        const val EARLIEST_DATE = "0000-01-01"
    }
}
