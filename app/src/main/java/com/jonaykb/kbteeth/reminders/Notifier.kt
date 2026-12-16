package com.jonaykb.kbteeth.reminders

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
            NotificationChannel(CHANNEL, "Recordatorios de dientes", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Avisos para lavarte los dientes"
            }
        )
    }

    fun show(context: Context, kind: Kind, nags: Int) {
        val nmc = NotificationManagerCompat.from(context)
        if (!nmc.areNotificationsEnabled()) return
        ensureChannel(context)

        val store = Store(context)
        val how = when (store.method) {
            Method.NFC -> "Ve al baño y acerca el móvil a la etiqueta NFC."
            Method.QR -> "Ve al baño y escanea el código QR."
            Method.BUTTON ->
                if (store.timerEnabled) "Pulsa \"Empezar a lavarme\" y sigue el temporizador."
                else "Cuando termines, pulsa \"Ya me he lavado\"."
        }
        val (title, text) = when {
            nags > 0 -> "Aún no te has lavado los dientes" to "Aviso ${nags + 1}. $how"
            kind == Kind.MORNING -> "Buenos días: toca lavarse los dientes" to how
            kind == Kind.MIDDAY -> "Después de comer: toca lavarse los dientes" to how
            store.mode == com.jonaykb.kbteeth.data.Mode.FIXED -> "Antes de dormir: lávate los dientes" to how
            else -> {
                val bed = Planner.bedtimeFor(store, store.load(Kind.NIGHT).anchor)
                "Prepárate para dormir" to
                    "Lávate los dientes y a la cama sobre las ${formatTime(bed)}."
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
            Method.QR -> "Escanear QR" to MainActivity.ACTION_SCAN_QR
            Method.BUTTON ->
                (if (store.timerEnabled) "Empezar a lavarme" else "Ya me he lavado") to MainActivity.ACTION_BRUSH_NOW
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
