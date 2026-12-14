package com.jonaykb.kbteeth.data

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Los dos momentos del día en los que hay que lavarse los dientes. */
enum class Kind(val key: String, val requestCode: Int, val notificationId: Int) {
    MORNING("morning", 1, 101),
    NIGHT("night", 2, 102),
}

/**
 * Estado de un recordatorio.
 *
 * @param at momento del próximo aviso (0 = no hay aviso pendiente).
 * @param windowStart un lavado registrado a partir de aquí cuenta para este recordatorio.
 * @param anchor hora de despertar (alarma) con la que se calculó.
 * @param nags avisos ya mostrados.
 * @param doneFor hora de despertar cuyo recordatorio ya se cerró (para no repetirlo).
 */
data class ReminderState(
    val at: Long = 0L,
    val windowStart: Long = 0L,
    val anchor: Long = 0L,
    val nags: Int = 0,
    val doneFor: Long = 0L,
)

fun isXiaomi(): Boolean =
    listOf(android.os.Build.MANUFACTURER, android.os.Build.BRAND).any {
        it.equals("xiaomi", true) || it.equals("redmi", true) || it.equals("poco", true)
    }

/** Todo lo que guarda la app, en SharedPreferences. */
class Store(context: Context) {
    private val p: SharedPreferences =
        context.applicationContext.getSharedPreferences("kbteeth", Context.MODE_PRIVATE)

    // --- Ajustes ---
    var morningDelayMin by int("morningDelayMin", 20)
    var sleepMinutes by int("sleepMinutes", 8 * 60)
    var nightLeadMin by int("nightLeadMin", 30)
    var nagIntervalMin by int("nagIntervalMin", 15)
    var maxNags by int("maxNags", 8)
    /** Hora de despertar (minutos desde las 00:00) si no hay ninguna alarma próxima. */
    var fallbackWakeMin by int("fallbackWakeMin", 9 * 60)
    /**
     * Minutos que se suman a la alarma detectada cuando falta más de ese tiempo para ella.
     * Los Xiaomi (MIUI/HyperOS) comunican la alarma 1 h antes de la real hasta que falta menos de 1 h.
     */
    var alarmFixMin by int("alarmFixMin", if (isXiaomi()) 60 else 0)

    /**
     * Última alarma leída tal cual la da el sistema y la hora real que se dedujo de ella.
     * Sirve para seguir corrigiendo la alarma adelantada de Xiaomi cuando ya falta menos
     * de una hora para la hora falsa.
     */
    var alarmRaw: Long
        get() = p.getLong("alarmRaw", 0L)
        set(v) { p.edit().putLong("alarmRaw", v).commit() }
    var alarmReal: Long
        get() = p.getLong("alarmReal", 0L)
        set(v) { p.edit().putLong("alarmReal", v).commit() }
    /** Tiempo mínimo entre dos registros con la etiqueta. */
    var cooldownMin by int("cooldownMin", 180)
    /** 0 = sistema, 1 = claro, 2 = oscuro. */
    var themeMode by int("themeMode", 0)
    var timerEnabled: Boolean
        get() = p.getBoolean("timerEnabled", true)
        set(v) { p.edit().putBoolean("timerEnabled", v).commit() }
    var feedbackSound: Boolean
        get() = p.getBoolean("feedbackSound", true)
        set(v) { p.edit().putBoolean("feedbackSound", v).commit() }
    /** Última vez que se acercó la etiqueta (para ignorar lecturas repetidas al mantener el móvil). */
    var tagSeenAt: Long
        get() = p.getLong("tagSeenAt", 0L)
        set(v) { p.edit().putLong("tagSeenAt", v).commit() }
    /** Inicio del temporizador de 2 minutos en curso (0 = ninguno). */
    var timerStartedAt: Long
        get() = p.getLong("timerStartedAt", 0L)
        set(v) { p.edit().putLong("timerStartedAt", v).commit() }

    // --- Etiqueta NFC ---
    var tagToken: String?
        get() = p.getString("tagToken", null)
        set(v) { p.edit().putString("tagToken", v).commit() }
    var tagWritten: Boolean
        get() = p.getBoolean("tagWritten", false)
        set(v) { p.edit().putBoolean("tagWritten", v).commit() }

    var batteryAsked: Boolean
        get() = p.getBoolean("batteryAsked", false)
        set(v) { p.edit().putBoolean("batteryAsked", v).commit() }

    fun ensureToken(): String = tagToken ?: UUID.randomUUID().toString().also { tagToken = it }

    // --- Registro de lavados ---
    fun brushes(): List<Long> =
        p.getString("brushes", "")!!.split(',').mapNotNull { it.toLongOrNull() }.sorted()

    fun addBrush(time: Long) {
        val list = (brushes() + time).sorted().takeLast(2000)
        p.edit().putString("brushes", list.joinToString(",")).commit()
    }

    fun brushedSince(time: Long): Boolean = brushes().any { it >= time }

    // --- Estado de los recordatorios ---
    fun load(kind: Kind) = ReminderState(
        at = p.getLong("${kind.key}_at", 0L),
        windowStart = p.getLong("${kind.key}_windowStart", 0L),
        anchor = p.getLong("${kind.key}_anchor", 0L),
        nags = p.getInt("${kind.key}_nags", 0),
        doneFor = p.getLong("${kind.key}_doneFor", 0L),
    )

    fun save(kind: Kind, s: ReminderState) {
        p.edit()
            .putLong("${kind.key}_at", s.at)
            .putLong("${kind.key}_windowStart", s.windowStart)
            .putLong("${kind.key}_anchor", s.anchor)
            .putInt("${kind.key}_nags", s.nags)
            .putLong("${kind.key}_doneFor", s.doneFor)
            .commit()
    }

    private fun int(key: String, default: Int) = object : ReadWriteProperty<Any?, Int> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = p.getInt(key, default)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) {
            p.edit().putInt(key, value).commit()
        }
    }
}
