package com.jonaykb.kbteeth.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.jonaykb.kbteeth.data.Kind
import com.jonaykb.kbteeth.data.Mode
import com.jonaykb.kbteeth.data.ReminderState
import com.jonaykb.kbteeth.data.Store
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Calcula cuándo avisar a partir de la próxima alarma del móvil y programa los avisos.
 *
 * - Modo alarma (y dinámico, que parte de él):
 *   - Mañana: [Store.morningDelayMin] minutos después de que suene la alarma.
 *   - Noche: hora de dormir (alarma - [Store.sleepMinutes]) menos [Store.nightLeadMin].
 *   - Si no hay alarma en las próximas 30 h se usa [Store.fallbackWakeMin].
 * - Modo de horas fijas: siempre a [Store.fixedMorningMin] / [Store.fixedNightMin].
 * - Mediodía (si te lavas 3 veces): [Store.fixedMiddayMin] en todos los modos.
 * - En modo dinámico se suma el desplazamiento aprendido por [Learner].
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
        val source = info?.showIntent?.creatorPackage
        // Despertar de hoy ya cerrado (te lavaste o se dio por fallado): otra alarma ese mismo día
        // (una siesta, un recordatorio) no es despertarse y no debe abrir otra "mañana" ni mover la noche.
        val wokeAt = store.load(Kind.MORNING).doneFor
        fun secondAlarm(t: Long) = wokeAt > 0 && t > wokeAt && logicalDay(t) == logicalDay(wokeAt)
        // El calendario también usa setAlarmClock para los avisos de eventos: eso no es despertarse.
        val calendar = info != null && isCalendar(source)
        val alarmAt = if (info != null && !calendar) correctAlarm(store, info.triggerTime, now) else null
        val ignored = calendar || (alarmAt != null && secondAlarm(alarmAt))
        if (info != null && !ignored) {
            val alarm = alarmAt!!
            if (alarm > now && alarm - now <= 30 * 60 * MIN) {
                val local = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(alarm), ZoneId.systemDefault())
                val minute = local.hour * 60 + local.minute
                store.lastAlarmMin = minute
                store.setAlarmMinFor(local.dayOfWeek.value, minute)
                return Wake(alarm, true, source)
            }
        }

        // Si un evento tapa la alarma de verdad, se supone que sonará como la última de ese mismo día
        // de la semana (o, si aún no se conoce, como la última alarma o el último despertar registrado).
        val zone = ZoneId.systemDefault()
        val lastWake = wokeAt
        fun minuteFor(date: LocalDate): Int = when {
            !ignored -> store.fallbackWakeMin
            store.alarmMinFor(date.dayOfWeek.value) >= 0 -> store.alarmMinFor(date.dayOfWeek.value)
            store.lastAlarmMin >= 0 -> store.lastAlarmMin
            lastWake > 0 -> ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(lastWake), zone)
                .let { it.hour * 60 + it.minute }
            else -> store.fallbackWakeMin
        }
        var date = LocalDate.now(zone)
        var candidate = ZonedDateTime.of(date, LocalTime.of(minuteFor(date) / 60, minuteFor(date) % 60), zone)
        if (candidate.toInstant().toEpochMilli() <= now || secondAlarm(candidate.toInstant().toEpochMilli())) {
            date = date.plusDays(1)
            candidate = ZonedDateTime.of(date, LocalTime.of(minuteFor(date) / 60, minuteFor(date) % 60), zone)
        }
        return Wake(candidate.toInstant().toEpochMilli(), false)
    }

    /** Día al que pertenece un momento; cambia a las 4:00 (trasnochar sigue siendo el día anterior). */
    private fun logicalDay(t: Long): LocalDate =
        ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(t - 4 * 60 * MIN), ZoneId.systemDefault()).toLocalDate()

    private fun isCalendar(pkg: String?) = pkg != null && pkg.contains("calendar", ignoreCase = true)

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

    /**
     * Un ciclo de aviso.
     * @param base primer aviso sin el desplazamiento aprendido.
     * @param anchor identifica el ciclo (la alarma en modo alarma; la hora fijada si no).
     * @param windowStart un lavado desde aquí cuenta para este ciclo.
     */
    data class Plan(val base: Long, val offset: Int, val anchor: Long, val windowStart: Long) {
        val at get() = base + offset * MIN
    }

    /** Próxima vez que toca [minuteOfDay] (el día cambia a las 4:00), sin contar ciclos ya pasados. */
    private fun nextOccurrence(store: Store, minuteOfDay: Int, now: Long): Long {
        val zone = ZoneId.systemDefault()
        val logicalToday = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(now - 4 * 60 * MIN), zone).toLocalDate()
        val t = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
        val span = (store.maxNags * store.nagIntervalMin + 30) * MIN
        for (d in 0L..1L) {
            var date = logicalToday.plusDays(d)
            if (minuteOfDay < 4 * 60) date = date.plusDays(1)
            val occ = ZonedDateTime.of(date, t, zone).toInstant().toEpochMilli()
            if (occ + span > now) return occ
        }
        return ZonedDateTime.of(logicalToday.plusDays(2), t, zone).toInstant().toEpochMilli()
    }

    /** Ciclo que toca ahora para [kind], según el modo. */
    fun planFor(store: Store, kind: Kind, wake: Long, now: Long): Plan {
        val mode = store.mode
        val offset = if (mode == Mode.DYNAMIC) store.offset(kind) else 0
        return when {
            kind == Kind.MIDDAY || mode == Mode.FIXED -> {
                val minute = when (kind) {
                    Kind.MORNING -> store.fixedMorningMin
                    Kind.MIDDAY -> store.fixedMiddayMin
                    Kind.NIGHT -> store.fixedNightMin
                }
                val occ = nextOccurrence(store, minute, now)
                val window = when (kind) {
                    Kind.MORNING -> occ - 4 * 60 * MIN
                    Kind.MIDDAY -> occ - 2 * 60 * MIN
                    Kind.NIGHT -> occ - 3 * 60 * MIN
                }
                Plan(occ, offset, occ, minOf(window, occ + (offset - 30) * MIN))
            }
            kind == Kind.MORNING -> Plan(
                wake + store.morningDelayMin * MIN, offset, wake, wake - 30 * MIN,
            )
            else -> {
                val base = bedtimeFor(store, wake) - store.nightLeadMin * MIN
                Plan(base, offset, wake, minOf(base, base + offset * MIN) - 2 * 60 * MIN)
            }
        }
    }

    /** Recalcula los recordatorios y los (re)programa. Se puede llamar las veces que haga falta. */
    @Synchronized
    fun replan(context: Context) {
        val store = Store(context)
        val now = System.currentTimeMillis()
        val wake = nextWake(context, store, now).time
        val active = store.activeKinds()

        Kind.entries.forEach { kind ->
            var s = store.load(kind)
            if (kind !in active) {
                if (s.at != 0L) Notifier.cancel(context, kind)
                store.save(kind, ReminderState(doneFor = s.doneFor))
                return@forEach
            }
            // Una "mañana" abierta por una segunda alarma del mismo día (versiones anteriores): se cierra.
            if (kind == Kind.MORNING && s.at != 0L && s.doneFor > 0 && s.anchor > s.doneFor &&
                logicalDay(s.anchor) == logicalDay(s.doneFor)
            ) {
                Notifier.cancel(context, kind)
                s = s.copy(at = 0L, nags = 0)
                store.save(kind, s)
            }
            val plan = planFor(store, kind, wake, now)
            // Ciclo en marcha (ya avisando, o ya pasó su alarma): se mantiene.
            var locked = s.at != 0L && (s.nags > 0 || s.anchor <= now)
            // La alarma se movió a más tarde esa misma mañana y aún no te has lavado (p. ej. la hora
            // falsa de Xiaomi ya pasó y ahora se ve la real): se vuelve a empezar desde la nueva.
            if (locked && kind == Kind.MORNING && store.mode != Mode.FIXED && s.doneFor != s.anchor &&
                plan.anchor != s.anchor && plan.anchor > now && plan.anchor - s.anchor <= 3 * 60 * MIN
            ) {
                Notifier.cancel(context, kind)
                locked = false
            }
            if (!locked) {
                s = if (s.doneFor == plan.anchor) {
                    s.copy(at = 0L, nags = 0)
                } else {
                    ReminderState(
                        at = maxOf(plan.at, now + MIN / 2),
                        windowStart = plan.windowStart,
                        anchor = plan.anchor,
                        nags = 0,
                        doneFor = s.doneFor,
                        base = plan.base,
                        offset = plan.offset,
                    )
                }
            }
            store.save(kind, s)
        }

        Kind.entries.forEach { schedule(context, it, store.load(it).at) }
        scheduleTick(context, now + TICK_EVERY)
        BrushChange.check(context)
        Rinse.check(context)
        com.jonaykb.kbteeth.social.Social.check(context)
        WeeklySummary.check(context)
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
