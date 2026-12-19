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
import com.jonaykb.kbteeth.data.Kind
import com.jonaykb.kbteeth.data.RinseMoment
import com.jonaykb.kbteeth.data.Store

/**
 * Enjuague bucal. Si se usa "más tarde", al registrar el lavado se programa un aviso para
 * [Store.rinseDelayMin] minutos después; el aviso abre la cuenta atrás del enjuague.
 */
object Rinse {
    const val ACTION_DUE = "com.jonaykb.kbteeth.RINSE_DUE"
    private const val CHANNEL = "rinse"
    private const val NOTIFICATION_ID = 301
    private const val REQUEST = 8
    /** Pasado este tiempo sin hacerlo, el aviso deja de tener sentido (ya habrás comido o dormido). */
    private const val EXPIRES_MS = 3 * 60 * 60_000L

    /** Tras un lavado de [kind] a las [time]: apunta el aviso si toca (lo programa [check]). */
    fun afterBrush(store: Store, kind: Kind, time: Long) {
        if (!store.rinseAfter(kind) || store.rinseMoment != RinseMoment.LATER) return
        store.rinseDueAt = time + store.rinseDelayMin * 60_000L
    }

    /** Enjuague hecho. */
    fun record(context: Context, time: Long = System.currentTimeMillis()) {
        val store = Store(context)
        store.addRinse(time)
        com.jonaykb.kbteeth.social.Social.record(context, "rinse", time, method = "")
        store.rinseDueAt = 0L
        store.rinseStartedAt = 0L
        check(context)
    }

    /** Muestra el aviso si ya toca, o lo programa. Se llama en cada recálculo de avisos. */
    fun check(context: Context) {
        val store = Store(context)
        val now = System.currentTimeMillis()
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            context, REQUEST,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_DUE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val due = store.rinseDueAt
        when {
            due == 0L || !store.rinseEnabled || now - due > EXPIRES_MS -> {
                if (due != 0L) store.rinseDueAt = 0L
                am.cancel(pi)
                cancel(context)
            }
            now >= due -> if (store.rinseNotifiedFor != due) {
                store.rinseNotifiedFor = due
                show(context, store)
            }
            else -> {
                cancel(context)
                if (Planner.canExact(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pi)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pi)
            }
        }
    }

    private fun show(context: Context, store: Store) {
        val nmc = NotificationManagerCompat.from(context)
        if (!nmc.areNotificationsEnabled()) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Enjuague bucal", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Aviso para usar el enjuague un rato después de lavarte"
            }
        )
        fun open(action: String?, code: Int) = PendingIntent.getActivity(
            context, code,
            Intent(context, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = "Enjuágate ${store.rinseSeconds} segundos y escúpelo. Después, nada de comer ni beber en 30 minutos."
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Toca el enjuague bucal")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open(MainActivity.ACTION_RINSE_NOW, REQUEST))
            .setAutoCancel(true)
            .setTimeoutAfter(EXPIRES_MS)
            .addAction(0, "Empezar enjuague", open(MainActivity.ACTION_RINSE_NOW, REQUEST + 1))
            .build()
        try {
            nmc.notify(NOTIFICATION_ID, n)
        } catch (_: SecurityException) {
        }
    }

    private fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
}
