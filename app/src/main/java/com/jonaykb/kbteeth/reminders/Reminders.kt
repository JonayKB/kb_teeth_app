package com.jonaykb.kbteeth.reminders

import android.content.Context
import com.jonaykb.kbteeth.data.Kind
import com.jonaykb.kbteeth.data.Store

object Reminders {
    /** Salta el aviso de [kind]: comprueba si ya te lavaste los dientes y, si no, avisa e insiste. */
    fun fire(context: Context, kind: Kind) {
        val store = Store(context)
        val now = System.currentTimeMillis()
        val s = store.load(kind)
        when {
            s.at == 0L -> Unit
            store.brushedSince(s.windowStart) -> {
                conclude(store, kind)
                Notifier.cancel(context, kind)
            }
            s.nags >= store.maxNags -> conclude(store, kind)
            else -> {
                Notifier.show(context, kind, s.nags)
                store.save(kind, s.copy(nags = s.nags + 1, at = now + store.nagIntervalMin * 60_000L))
            }
        }
        Planner.replan(context)
    }

    /** Hasta cuándo no se puede volver a registrar (null = se puede ya). */
    fun cooldownUntil(store: Store, now: Long = System.currentTimeMillis()): Long? {
        val last = store.brushes().lastOrNull() ?: return null
        val until = last + store.cooldownMin * 60_000L
        return until.takeIf { it > now }
    }

    sealed interface Result {
        data class Recorded(val time: Long) : Result
        data class Cooldown(val last: Long, val until: Long) : Result
    }

    /** Registra un lavado (etiqueta NFC o registro de emergencia), respetando el tiempo de espera. */
    fun recordBrush(context: Context, time: Long = System.currentTimeMillis()): Result {
        val store = Store(context)
        cooldownUntil(store, time)?.let { return Result.Cooldown(store.brushes().last(), it) }
        store.addBrush(time)
        Kind.entries.forEach { kind ->
            val s = store.load(kind)
            if (s.at != 0L && s.windowStart <= time) {
                conclude(store, kind)
                Notifier.cancel(context, kind)
            }
        }
        Planner.replan(context)
        return Result.Recorded(time)
    }

    private fun conclude(store: Store, kind: Kind) {
        val s = store.load(kind)
        store.save(kind, s.copy(at = 0L, nags = 0, doneFor = s.anchor))
    }
}
