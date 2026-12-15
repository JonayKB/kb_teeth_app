package com.jonaykb.kbteeth.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.jonaykb.kbteeth.MainActivity
import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.data.Store
import com.jonaykb.kbteeth.ui.Stats
import com.jonaykb.kbteeth.ui.today
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/**
 * Resumen de la semana anterior (lunes a domingo), el lunes a las 9:30: días completos,
 * lavados hechos, comparación con la semana previa y racha.
 */
object WeeklySummary {
    const val ACTION_DUE = "com.jonaykb.kbteeth.WEEKLY_DUE"

    private const val CHANNEL = "weekly_summary"
    private const val NOTIFICATION_ID = 301
    private const val REQUEST = 8
    private val AT = LocalTime.of(9, 30)

    /** Lunes de la semana en curso. */
    private fun thisMonday(day: LocalDate = LocalDate.now()) = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    private fun millis(day: LocalDate) = day.atTime(AT).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Muestra el resumen si toca, o programa el siguiente. Se llama en cada recálculo de avisos. */
    fun check(context: Context) {
        val store = Store(context)
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            context, REQUEST,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_DUE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (!store.weeklyEnabled) {
            am.cancel(pi)
            return
        }
        val monday = thisMonday()
        val now = System.currentTimeMillis()
        // La primera vez no se resume una semana en la que la app aún no se usaba.
        if (store.weeklyNotifiedFor == 0L) store.weeklyNotifiedFor = monday.toEpochDay()
        if (now >= millis(monday) && store.weeklyNotifiedFor < monday.toEpochDay()) {
            store.weeklyNotifiedFor = monday.toEpochDay()
            show(context, store, monday.minusWeeks(1))
        }
        val next = if (now < millis(monday)) monday else monday.plusWeeks(1)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis(next), pi)
    }

    /** Días completos y lavados (sin contar los que pasan del objetivo) de la semana que empieza en [from]. */
    private fun week(stats: Stats, from: LocalDate): Pair<Int, Int> {
        val days = (0L until 7L).map { from.plusDays(it) }
        return days.count { stats.complete(it) } to days.sumOf { stats.count(it).coerceAtMost(stats.goal) }
    }

    fun text(store: Store, from: LocalDate): Pair<String, String> {
        val stats = Stats.of(store)
        val (complete, done) = week(stats, from)
        val (before, _) = week(stats, from.minusWeeks(1))
        val title = when {
            complete == 7 -> "Semana perfecta: 7 de 7 días"
            complete >= 5 -> "Buena semana: $complete de 7 días"
            else -> "Tu semana: $complete de 7 días completos"
        }
        val trend = when {
            complete > before -> "${complete - before} ${if (complete - before == 1) "día más" else "días más"} que la anterior."
            complete < before -> "${before - complete} ${if (before - complete == 1) "día menos" else "días menos"} que la anterior."
            else -> "Igual que la semana anterior."
        }
        val streak = stats.streak(today())
        val body = "Te lavaste los dientes $done de ${stats.goal * 7} veces. $trend" +
            if (streak > 0) " Racha actual: $streak ${if (streak == 1) "día" else "días"}." else ""
        return title to body
    }

    private fun show(context: Context, store: Store, from: LocalDate) {
        val nmc = NotificationManagerCompat.from(context)
        if (!nmc.areNotificationsEnabled()) return
        // Sin ningún lavado registrado no hay nada que resumir.
        if (store.brushes().none { it < millis(from.plusWeeks(1)) }) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Resumen semanal", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Cada lunes, cómo fue la semana anterior"
            }
        )
        val open = PendingIntent.getActivity(
            context, REQUEST, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val (title, body) = text(store, from)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            nmc.notify(NOTIFICATION_ID, n)
        } catch (_: SecurityException) {
        }
    }
}
