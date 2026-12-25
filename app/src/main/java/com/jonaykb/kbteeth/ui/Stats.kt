package com.jonaykb.kbteeth.ui

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * Cálculos sobre el historial de lavados.
 *
 * @param jokers comodín: un día sin completar por semana (de lunes a domingo) no rompe la racha (no
 * suma, pero tampoco la corta). Solo tapa un día suelto entre días completos.
 */
class Stats(brushes: List<Long>, val goal: Int = 2, val jokers: Boolean = false) {
    companion object {
        fun of(store: com.jonaykb.kbteeth.data.Store) =
            Stats(store.brushes(), store.dailyGoal, store.jokerEnabled)

        /** Lunes de la semana de [day]: el comodín se renueva cada lunes. */
        fun weekOf(day: LocalDate) = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }

    val byDay: Map<LocalDate, List<Long>> = brushes.groupBy { logicalDate(it) }

    fun count(day: LocalDate) = byDay[day]?.size ?: 0

    fun complete(day: LocalDate) = count(day) >= goal

    /** Racha que termina en [end] (hacia atrás) y días tapados con comodín. */
    private fun walk(end: LocalDate): Pair<Int, List<LocalDate>> {
        var day = end
        var n = 0
        val used = mutableListOf<LocalDate>()
        while (true) {
            if (complete(day)) {
                n++
            } else {
                val free = used.none { weekOf(it) == weekOf(day) }
                // El comodín solo une dos tramos: el día anterior tiene que estar completo.
                if (!jokers || !free || !complete(day.minusDays(1))) break
                used += day
            }
            day = day.minusDays(1)
        }
        return n to used
    }

    private fun streakEnd(today: LocalDate) = if (complete(today)) today else today.minusDays(1)

    /** Días seguidos con todos los lavados, terminando hoy (si ya está completo) o ayer. */
    fun streak(today: LocalDate = today()): Int = walk(streakEnd(today)).first

    /** Días de la racha actual salvados con comodín (del más reciente al más antiguo). */
    fun jokersUsed(today: LocalDate = today()): List<LocalDate> = walk(streakEnd(today)).second

    /** El comodín se puede usar si la racha actual no ha gastado ya el de esta semana. */
    fun jokerAvailable(today: LocalDate = today()): Boolean =
        jokers && jokersUsed(today).none { weekOf(it) == weekOf(today) }

    fun bestStreak(): Int = byDay.keys.filter { complete(it) }.maxOfOrNull { walk(it).first } ?: 0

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
