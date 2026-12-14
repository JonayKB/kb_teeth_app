package com.jonaykb.kbteeth.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.jonaykb.kbteeth.data.Kind
import com.jonaykb.kbteeth.data.ReminderState
import com.jonaykb.kbteeth.data.Store
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Calcula cuándo avisar a partir de la próxima alarma del móvil y programa los avisos.
 *
 * - Mañana: [Store.morningDelayMin] minutos después de que suene la alarma.
 * - Noche: hora de dormir (alarma - [Store.sleepMinutes]) menos [Store.nightLeadMin].
 * - Si no hay alarma en las próximas 30 h se usa [Store.fallbackWakeMin].
 */
object Planner {
    const val ACTION_REMINDER = "com.jonaykb.kbteeth.REMINDER"
    const val ACTION_TICK = "com.jonaykb.kbteeth.TICK"
    const val EXTRA_KIND = "kind"

    private const val MIN = 60_000L
    private const val TICK_REQUEST = 3
    private const val TICK_EVERY = 2 * 60 * MIN

    /** @param source paquete de la app que puso la alarma (null si no se sabe o no hay alarma). */
    data class Wake(val time: Long, val fromAlarm: Boolean, val source: String? = null)

    fun nextWake(context: Context, store: Store, now: Long = System.currentTimeMillis()): Wake {
        val am = context.getSystemService(AlarmManager::class.java)
        val info = am.nextAlarmClock
        val raw = info?.triggerTime
        val alarm = raw?.let { correctAlarm(store, it, now) }
        if (alarm != null && alarm > now && alarm - now <= 30 * 60 * MIN) {
            return Wake(alarm, true, info.showIntent?.creatorPackage)
        }

        val zone = ZoneId.systemDefault()
        val t = LocalTime.of(store.fallbackWakeMin / 60, store.fallbackWakeMin % 60)
        var candidate = ZonedDateTime.of(LocalDate.now(zone), t, zone)
        if (candidate.toInstant().toEpochMilli() <= now) candidate = candidate.plusDays(1)
        return Wake(candidate.toInstant().toEpochMilli(), false)
    }

    /**
     * El reloj de Xiaomi (HyperOS/MIUI) anuncia la alarma [Store.alarmFixMin] antes de la real
     * mientras falte más que eso, y la hora buena solo en el último tramo. Una misma lectura
     * (p. ej. 5:30) puede ser falsa (real 6:30) o real según cuándo se vio por primera vez, así
     * que la primera deducción se guarda y se reutiliza mientras el sistema dé la misma hora.
     */
    fun correctAlarm(store: Store, raw: Long, now: Long): Long {
        val fix = store.alarmFixMin * MIN
        if (fix <= 0) return raw
        if (raw == store.alarmRaw && store.alarmReal >= raw) return store.alarmReal
        // Margen de 2 min: HyperOS pasa a la hora real justo cuando falta exactamente [fix].
        val real = if (raw - now > fix + 2 * MIN) raw + fix else raw
        store.alarmRaw = raw
        store.alarmReal = real
        return real
    }

    /** Hora de dormir recomendada para la próxima vez que te despiertes. */
    fun bedtimeFor(store: Store, wake: Long) = wake - store.sleepMinutes * MIN

    /** Recalcula los recordatorios y los (re)programa. Se puede llamar las veces que haga falta. */
    @Synchronized
    fun replan(context: Context) {
        val store = Store(context)
        val now = System.currentTimeMillis()
        val wake = nextWake(context, store, now).time

        // Mañana: si su alarma ya sonó, se mantiene (está pendiente o insistiendo).
        var m = store.load(Kind.MORNING)
        var morningRung = m.at != 0L && m.anchor <= now
        // La alarma se movió a más tarde esa misma mañana y aún no te has lavado (p. ej. la
        // hora falsa de Xiaomi ya pasó y ahora se ve la real): se vuelve a empezar desde la nueva.
        if (morningRung && m.doneFor != m.anchor && m.doneFor != wake && wake > now && wake - m.anchor <= 3 * 60 * MIN) {
            Notifier.cancel(context, Kind.MORNING)
            morningRung = false
            m = m.copy(at = 0L)
        }
        if (!morningRung && m.doneFor != wake) {
            m = m.copy(
                at = wake + store.morningDelayMin * MIN,
                windowStart = wake - 30 * MIN,
                anchor = wake,
                nags = 0,
            )
        }
        store.save(Kind.MORNING, m)

        // Noche: si ya está insistiendo, se mantiene.
        var n = store.load(Kind.NIGHT)
        val nightNagging = n.at != 0L && n.nags > 0
        if (!nightNagging) {
            n = if (n.doneFor == wake) {
                n.copy(at = 0L, nags = 0)
            } else {
                val nightAt = bedtimeFor(store, wake) - store.nightLeadMin * MIN
                ReminderState(
                    at = maxOf(nightAt, now + MIN / 2),
                    windowStart = nightAt - 2 * 60 * MIN,
                    anchor = wake,
                    nags = 0,
                    doneFor = n.doneFor,
                )
            }
        }
        store.save(Kind.NIGHT, n)

        Kind.entries.forEach { schedule(context, it, store.load(it).at) }
        scheduleTick(context, now + TICK_EVERY)
        com.jonaykb.kbteeth.widget.TodayWidget.updateAll(context)
    }

    fun canExact(context: Context): Boolean {
        val am = context.getSystemService(AlarmManager::class.java)
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
    }

    private fun schedule(context: Context, kind: Kind, at: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = reminderIntent(context, kind)
        if (at == 0L) {
            am.cancel(pi)
            return
        }
        val time = maxOf(at, System.currentTimeMillis() + 5_000)
        if (canExact(context)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pi)
        }
    }

    private fun scheduleTick(context: Context, at: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            context, TICK_REQUEST,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_TICK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    private fun reminderIntent(context: Context, kind: Kind): PendingIntent =
        PendingIntent.getBroadcast(
            context, kind.requestCode,
            Intent(context, ReminderReceiver::class.java)
                .setAction(ACTION_REMINDER)
                .putExtra(EXTRA_KIND, kind.name),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
