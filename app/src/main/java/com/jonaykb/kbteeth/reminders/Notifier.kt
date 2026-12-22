package com.jonaykb.kbteeth.reminders

import com.jonaykb.kbteeth.str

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
import com.jonaykb.kbteeth.data.Method
import com.jonaykb.kbteeth.data.Store
import com.jonaykb.kbteeth.ui.formatTime

object Notifier {
    private const val CHANNEL = "reminders"

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, str(R.string.channel_reminders), NotificationManager.IMPORTANCE_HIGH).apply {
                description = str(R.string.channel_reminders_text)
            }
        )
    }

    fun show(context: Context, kind: Kind, nags: Int) {
        val nmc = NotificationManagerCompat.from(context)
        if (!nmc.areNotificationsEnabled()) return
        ensureChannel(context)

        val store = Store(context)
        val how = when (store.method) {
            Method.NFC -> str(R.string.notif_how_nfc)
            Method.QR -> str(R.string.notif_how_qr)
            Method.BUTTON ->
                if (store.timerEnabled) str(R.string.notif_how_timer)
                else str(R.string.notif_how_button)
        }
        val (title, text) = when {
            nags > 0 -> str(R.string.notif_nag) to str(R.string.notif_nag_text, nags + 1, how)
            kind == Kind.MORNING -> str(R.string.notif_morning) to how
            kind == Kind.MIDDAY -> str(R.string.notif_midday) to how
            store.mode == com.jonaykb.kbteeth.data.Mode.FIXED -> str(R.string.notif_night_fixed) to how
            else -> {
                val bed = Planner.bedtimeFor(store, store.load(Kind.NIGHT).anchor)
                str(R.string.notif_bed) to
                    str(R.string.notif_bed_text, formatTime(bed))
            }
        }

        val open = PendingIntent.getActivity(
            context, kind.requestCode,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // Con la etiqueta no hay botón de "hecho": solo cuenta si la escaneas en el baño.
        val action = when (store.method) {
            Method.NFC -> null
            Method.QR -> str(R.string.friends_scan_qr) to MainActivity.ACTION_SCAN_QR
            Method.BUTTON ->
                (if (store.timerEnabled) str(R.string.home_start) else str(R.string.home_done_button)) to MainActivity.ACTION_BRUSH_NOW
        }?.let { (label, intentAction) ->
            val pi = PendingIntent.getActivity(
                context, kind.requestCode + 10,
                Intent(context, MainActivity::class.java).setAction(intentAction)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            NotificationCompat.Action.Builder(0, label, pi).build()
        }
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setOngoing(true)
            .setAutoCancel(false)
            .apply { action?.let(::addAction) }
            .build()
        try {
            nmc.notify(kind.notificationId, notification)
        } catch (_: SecurityException) {
            // Sin permiso de notificaciones: no hay nada que hacer.
        }
    }

    fun cancel(context: Context, kind: Kind) {
        NotificationManagerCompat.from(context).cancel(kind.notificationId)
    }
}
