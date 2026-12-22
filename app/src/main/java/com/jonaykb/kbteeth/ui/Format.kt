package com.jonaykb.kbteeth.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.str

private val zone get() = ZoneId.systemDefault()

/**
 * Desfase horario (segundos) con el que se hizo cada lavado o enjuague, por su hora exacta. Lo
 * rellena [com.jonaykb.kbteeth.data.Store] al leer el historial. Así, si viajas a otro huso horario,
 * los lavados pasados siguen en su día y a su hora (la de donde estabas) y no se rompe la racha.
 */
object RecordedZones {
    @Volatile
    var offsets: Map<Long, Int> = emptyMap()
}

/** Zona de un momento: la de cuando se hizo, si es un lavado o enjuague guardado; si no, la actual. */
private fun zoneAt(millis: Long): ZoneId =
    RecordedZones.offsets[millis]?.let { java.time.ZoneOffset.ofTotalSeconds(it) } ?: zone
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
// Se leen cada vez: el idioma puede cambiar con la app abierta.
private val dayFmt get() = DateTimeFormatter.ofPattern(str(R.string.fmt_short_day), Locale.getDefault())
private val longDayFmt get() = DateTimeFormatter.ofPattern(str(R.string.fmt_long_day), Locale.getDefault())

/** El "día" de los lavados cambia a las 4:00: lavarse a las 00:30 cuenta como la noche anterior. */
private const val DAY_CUTOFF_MS = 4 * 60 * 60_000L

fun formatTime(millis: Long): String = Instant.ofEpochMilli(millis).atZone(zoneAt(millis)).format(timeFmt)

fun dateOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zoneAt(millis)).toLocalDate()

fun logicalDate(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis - DAY_CUTOFF_MS).atZone(zoneAt(millis)).toLocalDate()

fun today(): LocalDate = logicalDate(System.currentTimeMillis())

fun hourOf(millis: Long): Int = Instant.ofEpochMilli(millis).atZone(zoneAt(millis)).hour

/** Lavados entre las 4:00 y las 14:59 son de mañana; el resto, de noche. */
fun isMorning(millis: Long): Boolean = hourOf(millis) in 4..14

/**
 * A qué momento del día corresponde un lavado según cuántas veces al día te lavas.
 * Con 3: mañana de 4:00 a 11:59, mediodía de 12:00 a 16:59 y noche el resto.
 */
fun slotOf(millis: Long, goal: Int): com.jonaykb.kbteeth.data.Kind {
    val h = hourOf(millis)
    return when (goal) {
        1 -> com.jonaykb.kbteeth.data.Kind.NIGHT
        3 -> when (h) {
            in 4..11 -> com.jonaykb.kbteeth.data.Kind.MORNING
            in 12..16 -> com.jonaykb.kbteeth.data.Kind.MIDDAY
            else -> com.jonaykb.kbteeth.data.Kind.NIGHT
        }
        else -> if (isMorning(millis)) com.jonaykb.kbteeth.data.Kind.MORNING else com.jonaykb.kbteeth.data.Kind.NIGHT
    }
}

fun minuteOfDay(millis: Long): Int = Instant.ofEpochMilli(millis).atZone(zoneAt(millis)).let { it.hour * 60 + it.minute }

fun dayLabel(date: LocalDate): String {
    val today = LocalDate.now(zone)
    return when (date) {
        today -> str(R.string.day_today)
        today.plusDays(1) -> str(R.string.day_tomorrow)
        today.minusDays(1) -> str(R.string.day_yesterday)
        else -> date.format(dayFmt)
    }
}

fun longDate(date: LocalDate): String = date.format(longDayFmt)

/** "hoy a las 21:30", "mañana a las 06:20"... */
fun whenLabel(millis: Long) = str(R.string.fmt_day_at_time, dayLabel(dateOf(millis)), formatTime(millis))

/** "21:30" si es hoy; "mañana 06:20" si no. */
fun shortWhen(millis: Long): String {
    val d = dateOf(millis)
    return if (d == LocalDate.now(zone)) formatTime(millis) else str(R.string.fmt_day_time, dayLabel(d), formatTime(millis))
}

/** "las 21:30" si es hoy; "mañana a las 06:20" si no (para "a partir de ..."). */
fun fromLabel(millis: Long): String {
    val d = dateOf(millis)
    return if (d == LocalDate.now(zone)) str(R.string.fmt_at_time, formatTime(millis))
    else str(R.string.fmt_day_at_time, dayLabel(d), formatTime(millis))
}

fun minutesLabel(min: Int) = "%02d:%02d".format(min / 60, min % 60)

fun durationLabel(min: Int) = when {
    min < 60 -> str(R.string.fmt_minutes, min)
    min % 60 == 0 -> str(R.string.fmt_hours, min / 60)
    else -> str(R.string.fmt_hours_minutes, min / 60, min % 60)
}

fun greeting(): String = when (hourOf(System.currentTimeMillis())) {
    in 6..12 -> str(R.string.greeting_morning)
    in 13..20 -> str(R.string.greeting_afternoon)
    else -> str(R.string.greeting_night)
}
