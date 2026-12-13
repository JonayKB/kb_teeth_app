package com.jonaykb.kbteeth.reminders

import android.content.Context
import com.jonaykb.kbteeth.data.Kind
import com.jonaykb.kbteeth.data.Store

object Reminders {
    private const val DUPLICATE_WINDOW = 5 * 60_000L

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

    /**
     * Registra un lavado (desde la etiqueta NFC o el registro de emergencia).
     * @return false si ya había uno registrado hace menos de 5 minutos.
     */
    fun recordBrush(context: Context, time: Long = System.currentTimeMillis()): Boolean {
        val store = Store(context)
        val last = store.brushes().lastOrNull()
        if (last != null && time - last < DUPLICATE_WINDOW) return false
        store.addBrush(time)
        Kind.entries.forEach { kind ->
            val s = store.load(kind)
            if (s.at != 0L && s.windowStart <= time) {
                conclude(store, kind)
                Notifier.cancel(context, kind)
            }
        }
        Planner.replan(context)
        return true
    }

    private fun conclude(store: Store, kind: Kind) {
        val s = store.load(kind)
        store.save(kind, s.copy(at = 0L, nags = 0, doneFor = s.anchor))
    }
}
