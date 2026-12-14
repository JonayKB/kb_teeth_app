package com.jonaykb.kbteeth.reminders

import com.jonaykb.kbteeth.data.Kind
import com.jonaykb.kbteeth.data.Mode
import com.jonaykb.kbteeth.data.Store
import kotlin.math.abs
import kotlin.math.pow

/**
 * Modo dinámico: aprende a qué hora avisarte en cada momento del día.
 *
 * Empieza exactamente como el modo de alarma (desplazamiento 0). Cada ciclo termina con un
 * resultado y, solo si se ha fallado, el aviso se mueve:
 * - Hacia las horas en las que sí te has lavado los últimos días (te avisa un poco antes).
 * - Lejos de las horas en las que te avisó y no hiciste caso.
 * - Sin datos, 15 min antes (antes de que te metas en otra cosa o te entre el sueño).
 *   El aviso que acaba de fallar nunca se repite tal cual.
 *
 * Mientras aciertes no se toca, así el aviso no da saltos.
 */
object Learner {
    enum class Outcome(val code: Char) {
        /** Te lavaste antes del primer aviso. */
        EARLY('E'),
        /** Te lavaste después de algún aviso. */
        PROMPTED('P'),
        /** Se acabaron los avisos sin lavarte. */
        MISSED('M'),
    }

    /**
     * @param day día del ciclo (epochDay del aviso).
     * @param used desplazamiento (min) con el que se avisó.
     * @param brushed minuto del lavado respecto a la hora base (null si no hubo lavado).
     */
    data class Entry(val day: Long, val used: Int, val outcome: Outcome, val brushed: Int?)

    private const val STEP = 15
    private const val KEEP = 21

    /** Límites del desplazamiento, en minutos respecto a la hora base de cada momento. */
    fun range(store: Store, kind: Kind): IntRange = when (kind) {
        // Nunca antes de que suene la alarma, como mucho 2 h después.
        Kind.MORNING -> -store.morningDelayMin..(120 - store.morningDelayMin)
        Kind.MIDDAY -> -90..120
        Kind.NIGHT -> -120..60
    }

    fun history(store: Store, kind: Kind): List<Entry> =
        store.outcomesRaw(kind).split(';').mapNotNull { e ->
            val f = e.split(':')
            if (f.size != 4) return@mapNotNull null
            val outcome = Outcome.entries.firstOrNull { it.code == f[2].firstOrNull() } ?: return@mapNotNull null
            Entry(f[0].toLongOrNull() ?: return@mapNotNull null, f[1].toIntOrNull() ?: 0, outcome, f[3].toIntOrNull())
        }

    /** Ciclos bien hechos / ciclos, de los últimos [days] registrados. */
    fun hitRate(store: Store, kind: Kind, days: Int = 14): Pair<Int, Int> {
        val h = history(store, kind).takeLast(days)
        return h.count { it.outcome != Outcome.MISSED } to h.size
    }

    /** Guarda el resultado de un ciclo y, en modo dinámico, recalcula el desplazamiento. */
    fun record(store: Store, kind: Kind, entry: Entry) {
        val list = history(store, kind).filter { it.day != entry.day } + entry
        store.setOutcomesRaw(
            kind,
            list.takeLast(KEEP).joinToString(";") { "${it.day}:${it.used}:${it.outcome.code}:${it.brushed ?: ""}" },
        )
        if (store.mode == Mode.DYNAMIC) store.setOffset(kind, next(store, kind, list.takeLast(KEEP)))
    }

    /** Siguiente desplazamiento a partir del historial. */
    fun next(store: Store, kind: Kind, history: List<Entry>): Int {
        val current = store.offset(kind)
        val last = history.lastOrNull() ?: return current
        if (last.outcome != Outcome.MISSED) return current

        val r = range(store, kind)
        val span = store.maxNags * store.nagIntervalMin
        // La hora que acaba de fallar no es candidata: algo hay que mover.
        val first = Math.floorDiv(r.first + STEP - 1, STEP) * STEP
        val candidates = (first..r.last step STEP).filter { it != current }
        fun score(c: Int): Double = history.reversed().withIndex().sumOf { (age, e) ->
            val w = 0.85.pow(age)
            val b = e.brushed
            val good = when {
                b == null -> 0.0
                c in (b - 45)..b -> 1.0 // avisarte un poco antes de cuando sí te lavaste
                c in (b + 1)..(b + 15) -> 0.3
                else -> 0.0
            }
            val bad = if (e.outcome == Outcome.MISSED && c in e.used..(e.used + span)) 1.0 else 0.0
            w * (good - bad)
        }
        val best = candidates.maxWithOrNull(
            compareBy<Int> { score(it) }.thenByDescending { abs(it - current) }.thenByDescending { abs(it) }
        ) ?: return current
        // Sin datos, todas puntúan igual y gana la más cercana: 15 min antes (o después si no cabe).
        return best
    }
}
