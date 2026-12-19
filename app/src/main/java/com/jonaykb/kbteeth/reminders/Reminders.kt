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
                conclude(store, kind, store.brushes().last { it >= s.windowStart })
                Notifier.cancel(context, kind)
            }
            s.nags >= store.maxNags -> {
                conclude(store, kind, null)
                Notifier.cancel(context, kind)
            }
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

    /** Registra un lavado (etiqueta NFC, QR, botón o registro de emergencia), respetando el tiempo de espera. */
    /**
     * @param timer se terminó el temporizador de 2 minutos (suma en la parte social).
     * @param method cómo se comprobó, para la parte social (null = el método elegido).
     */
    fun recordBrush(
        context: Context,
        time: Long = System.currentTimeMillis(),
        timer: Boolean = false,
        method: String? = null,
    ): Result {
        val store = Store(context)
        cooldownUntil(store, time)?.let { return Result.Cooldown(store.brushes().last(), it) }
        store.addBrush(time)
        Rinse.afterBrush(store, com.jonaykb.kbteeth.ui.slotOf(time, store.dailyGoal), time)
        // Un lavado cuenta para un solo momento: el más antiguo que esté abierto.
        Kind.entries
            .map { it to store.load(it) }
            .filter { (_, s) -> s.at != 0L && s.windowStart <= time }
            .minByOrNull { (_, s) -> s.windowStart }
            ?.let { (kind, _) ->
                conclude(store, kind, time)
                Notifier.cancel(context, kind)
            }
        com.jonaykb.kbteeth.social.Social.record(context, "brush", time, timer, method)
        Planner.replan(context)
        return Result.Recorded(time)
    }

    /** Cierra el ciclo de [kind] y apunta cómo fue. [brushedAt] = null si no te lavaste. */
    private fun conclude(store: Store, kind: Kind, brushedAt: Long?) {
        val s = store.load(kind)
        store.save(kind, s.copy(at = 0L, nags = 0, doneFor = s.anchor))
        if (s.base == 0L) return
        val outcome = when {
            brushedAt == null -> Learner.Outcome.MISSED
            s.nags == 0 -> Learner.Outcome.EARLY
            else -> Learner.Outcome.PROMPTED
        }
        Learner.record(
            store, kind,
            Learner.Entry(
                day = java.time.Instant.ofEpochMilli(s.base).atZone(java.time.ZoneId.systemDefault())
                    .toLocalDate().toEpochDay(),
                used = s.offset,
                outcome = outcome,
                brushed = brushedAt?.let { ((it - s.base) / 60_000L).toInt() },
            ),
        )
    }
}
