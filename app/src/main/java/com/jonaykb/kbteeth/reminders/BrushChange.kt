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
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Aviso para cambiar el cepillo cada [Store.brushChangeDays] días (la ADA recomienda cada 3-4 meses,
 * o antes si las cerdas están abiertas). Sale a las 20:00 del día que toca, con botones para
 * marcarlo como cambiado o recordarlo mañana.
 */
object BrushChange {
    const val ACTION_DUE = "com.jonaykb.kbteeth.BRUSH_DUE"
    const val ACTION_CHANGED = "com.jonaykb.kbteeth.BRUSH_CHANGED"
    const val ACTION_SNOOZE = "com.jonaykb.kbteeth.BRUSH_SNOOZE"

    private const val CHANNEL = "brush_change"
    private const val NOTIFICATION_ID = 201
    private const val REQUEST = 5
    private const val DAY = 24 * 60 * 60_000L

    /** Cuándo toca el aviso (null si está desactivado). */
    fun dueAt(store: Store): Long? {
        if (!store.brushChangeEnabled) return null
        val zone = ZoneId.systemDefault()
        val due = Instant.ofEpochMilli(store.brushChangedAt + store.brushChangeDays * DAY).atZone(zone)
            .toLocalDate().atTime(LocalTime.of(20, 0)).atZone(zone).toInstant().toEpochMilli()
        return maxOf(due, store.brushSnoozeUntil)
    }

    /** Días que lleva el cepillo actual. */
    fun ageDays(store: Store, now: Long = System.currentTimeMillis()) = ((now - store.brushChangedAt) / DAY).toInt()

    fun isDue(store: Store, now: Long = System.currentTimeMillis()) = dueAt(store)?.let { now >= it } == true

    /** Muestra el aviso si toca, o lo programa. Se llama en cada recálculo de avisos. */
    fun check(context: Context) {
        val store = Store(context)
        val now = System.currentTimeMillis()
        if (store.brushChangedAt == 0L) store.brushChangedAt = now
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            context, REQUEST,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_DUE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val due = dueAt(store)
        when {
            due == null -> {
                am.cancel(pi)
                cancel(context)
            }
            now >= due -> if (store.brushNotifiedAt < due) {
                store.brushNotifiedAt = now
                show(context, store)
            }
            else -> am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pi)
        }
    }

    /** Cepillo nuevo hoy. */
    fun markChanged(context: Context) {
        val store = Store(context)
        store.brushChangedAt = System.currentTimeMillis()
        store.brushSnoozeUntil = 0L
        cancel(context)
        check(context)
    }

    fun snooze(context: Context) {
        Store(context).brushSnoozeUntil = System.currentTimeMillis() + DAY
        cancel(context)
        check(context)
    }

    private fun show(context: Context, store: Store) {
        val nmc = NotificationManagerCompat.from(context)
        if (!nmc.areNotificationsEnabled()) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Cambio de cepillo", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Aviso para cambiar el cepillo cada pocos meses"
            }
        )
        fun action(action: String, code: Int) = PendingIntent.getBroadcast(
            context, code, Intent(context, ReminderReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = PendingIntent.getActivity(
            context, REQUEST, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = "Tu cepillo tiene ${ageDays(store)} días. Con las cerdas gastadas limpia mucho peor: toca uno nuevo " +
            "(o cambia el cabezal si es eléctrico)."
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Toca cambiar el cepillo")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "Ya lo he cambiado", action(ACTION_CHANGED, 6))
            .addAction(0, "Mañana", action(ACTION_SNOOZE, 7))
            .build()
        try {
            nmc.notify(NOTIFICATION_ID, n)
        } catch (_: SecurityException) {
        }
    }

    private fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
}
