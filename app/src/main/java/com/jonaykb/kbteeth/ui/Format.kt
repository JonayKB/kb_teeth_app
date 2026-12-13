package com.jonaykb.kbteeth.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val zone get() = ZoneId.systemDefault()
private val es = Locale("es", "ES")
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", es)
private val longDayFmt = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", es)

/** El "día" de los lavados cambia a las 4:00: lavarse a las 00:30 cuenta como la noche anterior. */
private const val DAY_CUTOFF_MS = 4 * 60 * 60_000L

fun formatTime(millis: Long): String = Instant.ofEpochMilli(millis).atZone(zone).format(timeFmt)

fun dateOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

fun logicalDate(millis: Long): LocalDate = dateOf(millis - DAY_CUTOFF_MS)

fun today(): LocalDate = logicalDate(System.currentTimeMillis())

fun hourOf(millis: Long): Int = Instant.ofEpochMilli(millis).atZone(zone).hour

/** Lavados entre las 4:00 y las 14:59 son de mañana; el resto, de noche. */
fun isMorning(millis: Long): Boolean = hourOf(millis) in 4..14

fun minuteOfDay(millis: Long): Int = Instant.ofEpochMilli(millis).atZone(zone).let { it.hour * 60 + it.minute }

fun dayLabel(date: LocalDate): String {
    val today = LocalDate.now(zone)
    return when (date) {
        today -> "hoy"
        today.plusDays(1) -> "mañana"
        today.minusDays(1) -> "ayer"
        else -> date.format(dayFmt)
    }
}

fun longDate(date: LocalDate): String = date.format(longDayFmt)

/** "hoy a las 21:30", "mañana a las 06:20"... */
fun whenLabel(millis: Long) = "${dayLabel(dateOf(millis))} a las ${formatTime(millis)}"

/** "21:30" si es hoy; "mañana 06:20" si no. */
fun shortWhen(millis: Long): String {
    val d = dateOf(millis)
    return if (d == LocalDate.now(zone)) formatTime(millis) else "${dayLabel(d)} ${formatTime(millis)}"
}

/** "las 21:30" si es hoy; "mañana a las 06:20" si no (para "a partir de ..."). */
fun fromLabel(millis: Long): String {
    val d = dateOf(millis)
    return if (d == LocalDate.now(zone)) "las ${formatTime(millis)}" else "${dayLabel(d)} a las ${formatTime(millis)}"
}

fun minutesLabel(min: Int) = "%02d:%02d".format(min / 60, min % 60)

fun durationLabel(min: Int) = when {
    min < 60 -> "$min min"
    min % 60 == 0 -> "${min / 60} h"
    else -> "${min / 60} h ${min % 60}"
}

fun greeting(): String = when (hourOf(System.currentTimeMillis())) {
    in 6..12 -> "Buenos días"
    in 13..20 -> "Buenas tardes"
    else -> "Buenas noches"
}
