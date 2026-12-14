package com.jonaykb.kbteeth.ui

import java.time.LocalDate

/** Cálculos sobre el historial de lavados. */
class Stats(brushes: List<Long>, val goal: Int = 2) {
    val byDay: Map<LocalDate, List<Long>> = brushes.groupBy { logicalDate(it) }

    fun count(day: LocalDate) = byDay[day]?.size ?: 0

    fun complete(day: LocalDate) = count(day) >= goal

    /** Días seguidos con todos los lavados, terminando hoy (si ya está completo) o ayer. */
    fun streak(today: LocalDate = today()): Int {
        var day = if (complete(today)) today else today.minusDays(1)
        var n = 0
        while (complete(day)) { n++; day = day.minusDays(1) }
        return n
    }

    fun bestStreak(): Int {
        var best = 0
        var run = 0
        var prev: LocalDate? = null
        byDay.keys.sorted().filter { complete(it) }.forEach { d ->
            run = if (prev != null && prev!!.plusDays(1) == d) run + 1 else 1
            best = maxOf(best, run)
            prev = d
        }
        return best
    }

    /** Días completos de los [days] anteriores a hoy. */
    fun completeLast(days: Int, today: LocalDate = today()) =
        (1..days).count { complete(today.minusDays(it.toLong())) }

    /** Hora media (minuto del día) de los lavados de un momento del día en los últimos 14 días. */
    fun averageMinute(kind: com.jonaykb.kbteeth.data.Kind, today: LocalDate = today()): Int? {
        val from = today.minusDays(14)
        val night = kind == com.jonaykb.kbteeth.data.Kind.NIGHT
        val mins = byDay.filterKeys { it > from }.values.flatten()
            .filter { slotOf(it, goal) == kind }
            .map { m -> minuteOfDay(m).let { if (night && it < 4 * 60) it + 24 * 60 else it } }
        if (mins.isEmpty()) return null
        return mins.average().toInt() % (24 * 60)
    }
}
