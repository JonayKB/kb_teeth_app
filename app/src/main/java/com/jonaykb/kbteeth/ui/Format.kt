package com.jonaykb.kbteeth.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val zone get() = ZoneId.systemDefault()
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale("es", "ES"))

fun formatTime(millis: Long): String = Instant.ofEpochMilli(millis).atZone(zone).format(timeFmt)

fun dateOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

fun dayLabel(date: LocalDate): String {
    val today = LocalDate.now(zone)
    return when (date) {
        today -> "hoy"
        today.plusDays(1) -> "mañana"
        today.minusDays(1) -> "ayer"
        else -> date.format(dayFmt)
    }
}

/** "hoy a las 21:30", "mañana a las 06:20"... */
fun whenLabel(millis: Long) = "${dayLabel(dateOf(millis))} a las ${formatTime(millis)}"

fun minutesLabel(min: Int) = "%02d:%02d".format(min / 60, min % 60)
