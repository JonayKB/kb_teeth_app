package com.jonaykb.kbteeth.data

import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.str

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Momentos del día en los que hay que lavarse los dientes (en orden). */
enum class Kind(val key: String, val requestCode: Int, val notificationId: Int, private val labelRes: Int) {
    MORNING("morning", 1, 101, R.string.kind_morning),
    MIDDAY("midday", 4, 103, R.string.kind_midday),
    NIGHT("night", 2, 102, R.string.kind_night),
    ;

    val label: String get() = str(labelRes)
}

/** Cómo se calculan los avisos. */
enum class Mode(private val labelRes: Int) {
    /** Siempre a la misma hora. */
    FIXED(R.string.mode_fixed),
    /** Mañana después de la alarma; noche según la hora a la que te levantas mañana. */
    ALARM(R.string.mode_alarm),
    /** Como [ALARM], pero cada aviso fallado se mueve hacia las horas en las que sí te lavas. */
    DYNAMIC(R.string.mode_dynamic),
    ;

    val label: String get() = str(labelRes)
}

/** Cómo se demuestra que te has lavado los dientes. */
enum class Method(private val labelRes: Int) {
    /** Acercar el móvil a la etiqueta NFC del baño (lo más difícil de engañar). */
    NFC(R.string.method_nfc),
    /** Escanear con la cámara un código QR impreso y pegado en el baño. */
    QR(R.string.method_qr),
    /** Pulsar un botón en la app o en el aviso. Sin comprobación. */
    BUTTON(R.string.method_button),
    ;

    val label: String get() = str(labelRes)
}

/** Cuándo usar el enjuague bucal. */
enum class RinseMoment(private val labelRes: Int) {
    /** Nada más terminar el cepillado, encadenado al temporizador. */
    AFTER(R.string.rinse_after),
    /**
     * Un rato después del lavado, con un aviso. Es lo que recomienda el NHS: enjuagarse justo
     * después se lleva el flúor que deja la pasta.
     */
    LATER(R.string.rinse_later),
    ;

    val label: String get() = str(labelRes)
}

/** Momentos activos según cuántas veces al día quieres lavarte. 1 = solo la noche (la más importante). */
fun kindsFor(goal: Int): List<Kind> = when (goal) {
    1 -> listOf(Kind.NIGHT)
    3 -> listOf(Kind.MORNING, Kind.MIDDAY, Kind.NIGHT)
    else -> listOf(Kind.MORNING, Kind.NIGHT)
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
    /** Hora del primer aviso sin el desplazamiento aprendido (para comparar días entre sí). */
    val base: Long = 0L,
    /** Desplazamiento aprendido (min) que se aplicó a [base] en este ciclo. */
    val offset: Int = 0,
)

fun isXiaomi(): Boolean =
    listOf(android.os.Build.MANUFACTURER, android.os.Build.BRAND).any {
        it.equals("xiaomi", true) || it.equals("redmi", true) || it.equals("poco", true)
    }

/** Todo lo que guarda la app, en SharedPreferences. */
class Store(context: Context) {
    companion object {
        fun prefs(context: Context): SharedPreferences =
            context.applicationContext.getSharedPreferences("kbteeth", Context.MODE_PRIVATE)
    }

    private val p: SharedPreferences = prefs(context)

    // --- Rutina ---
    /** Cuántas veces al día: 1, 2 o 3. */
    var dailyGoal by int("dailyGoal", 2)
    var modeIndex by int("mode", Mode.ALARM.ordinal)
    var mode: Mode
        get() = Mode.entries.getOrElse(modeIndex) { Mode.ALARM }
        set(v) { modeIndex = v.ordinal }
    /** Horas fijas (minutos desde las 00:00). La de mediodía se usa en todos los modos. */
    var fixedMorningMin by int("fixedMorningMin", 8 * 60)
    var fixedMiddayMin by int("fixedMiddayMin", 14 * 60 + 30)
    var fixedNightMin by int("fixedNightMin", 22 * 60 + 30)
    /** Comodín semanal: un día fallado por semana (de lunes a domingo) no rompe la racha. */
    var jokerEnabled: Boolean
        get() = p.getBoolean("jokerEnabled", true)
        set(v) { p.edit().putBoolean("jokerEnabled", v).commit() }

    // --- Cambio de cepillo ---
    var brushChangeEnabled: Boolean
        get() = p.getBoolean("brushChangeEnabled", true)
        set(v) { p.edit().putBoolean("brushChangeEnabled", v).commit() }
    /** Cada cuántos días cambiarlo (la ADA recomienda cada 3-4 meses). */
    var brushChangeDays by int("brushChangeDays", 90)
    /** Cuándo se cambió por última vez (0 = aún no se sabe; se toma la primera vez que se mira). */
    var brushChangedAt: Long
        get() = p.getLong("brushChangedAt", 0L)
        set(v) { p.edit().putLong("brushChangedAt", v).commit() }
    /** Aviso pospuesto hasta aquí. */
    var brushSnoozeUntil: Long
        get() = p.getLong("brushSnoozeUntil", 0L)
        set(v) { p.edit().putLong("brushSnoozeUntil", v).commit() }
    /** Último aviso de cambio mostrado (para no repetirlo). */
    var brushNotifiedAt: Long
        get() = p.getLong("brushNotifiedAt", 0L)
        set(v) { p.edit().putLong("brushNotifiedAt", v).commit() }

    // --- Enjuague bucal ---
    var rinseEnabled: Boolean
        get() = p.getBoolean("rinseEnabled", false)
        set(v) { p.edit().putBoolean("rinseEnabled", v).commit() }
    var rinseMomentIndex by int("rinseMoment", RinseMoment.LATER.ordinal)
    var rinseMoment: RinseMoment
        get() = RinseMoment.entries.getOrElse(rinseMomentIndex) { RinseMoment.LATER }
        set(v) { rinseMomentIndex = v.ordinal }
    /** Solo después del lavado de la noche (si no, después de todos). */
    var rinseNightOnly: Boolean
        get() = p.getBoolean("rinseNightOnly", true)
        set(v) { p.edit().putBoolean("rinseNightOnly", v).commit() }
    /** Lo que dura el enjuague (lo indica cada marca: 30 o 60 s). */
    var rinseSeconds by int("rinseSeconds", 30)
    /** En [RinseMoment.LATER], minutos entre el lavado y el aviso de enjuague. */
    var rinseDelayMin by int("rinseDelayMin", 30)
    /** Aviso de enjuague pendiente (0 = ninguno). */
    var rinseDueAt: Long
        get() = p.getLong("rinseDueAt", 0L)
        set(v) { p.edit().putLong("rinseDueAt", v).commit() }
    /** [rinseDueAt] cuyo aviso ya se mostró (para no repetirlo en cada recálculo). */
    var rinseNotifiedFor: Long
        get() = p.getLong("rinseNotifiedFor", 0L)
        set(v) { p.edit().putLong("rinseNotifiedFor", v).commit() }
    /** Inicio de la cuenta atrás del enjuague en curso (0 = ninguna). */
    var rinseStartedAt: Long
        get() = p.getLong("rinseStartedAt", 0L)
        set(v) { p.edit().putLong("rinseStartedAt", v).commit() }

    /** El enjuague toca después del lavado de [kind]. */
    fun rinseAfter(kind: Kind) = rinseEnabled && (!rinseNightOnly || kind == Kind.NIGHT)

    fun rinses(): List<Long> =
        p.getString("rinses", "")!!.split(',').mapNotNull { it.toLongOrNull() }.sorted()

    fun addRinse(time: Long) {
        val list = (rinses() + time).sorted().takeLast(2000)
        p.edit().putString("rinses", list.joinToString(",")).commit()
        saveOffsets(mapOf(time to currentOffset(time)))
    }

    // --- Social (ver social/Social.kt); todo es propio de este móvil y no va en la copia ---
    /** Sesión con el backend (null = sin entrar). */
    var socialToken: String?
        get() = p.getString("socialToken", null)
        set(v) { p.edit().putString("socialToken", v).commit() }
    var socialName: String
        get() = p.getString("socialName", "")!!
        set(v) { p.edit().putString("socialName", v).commit() }
    var socialCode: String
        get() = p.getString("socialCode", "")!!
        set(v) { p.edit().putString("socialCode", v).commit() }
    var socialShareTimes: Boolean
        get() = p.getBoolean("socialShareTimes", false)
        set(v) { p.edit().putBoolean("socialShareTimes", v).commit() }
    /** Eventos aún sin subir, en JSON. */
    var socialOutbox: String
        get() = p.getString("socialOutbox", "[]")!!
        set(v) { p.edit().putString("socialOutbox", v).commit() }
    var socialLastSync: Long
        get() = p.getLong("socialLastSync", 0L)
        set(v) { p.edit().putLong("socialLastSync", v).commit() }
    /** Última vez que se trajeron de la cuenta los lavados de otros móviles. */
    var socialLastPull: Long
        get() = p.getLong("socialLastPull", 0L)
        set(v) { p.edit().putLong("socialLastPull", v).commit() }
    /** Ya se subió a la cuenta todo el historial del móvil. */
    var socialBackfilled: Boolean
        get() = p.getBoolean("socialBackfilled", false)
        set(v) { p.edit().putBoolean("socialBackfilled", v).commit() }
    /** Huella de la última copia de ajustes guardada en la cuenta. */
    var socialBackupHash: String
        get() = p.getString("socialBackupHash", "")!!
        set(v) { p.edit().putString("socialBackupHash", v).commit() }
    /** Retos pendientes ya avisados (ids separados por ','). */
    var socialSeenInvites: String
        get() = p.getString("socialSeenInvites", "")!!
        set(v) { p.edit().putString("socialSeenInvites", v).commit() }

    // --- Logros y resumen semanal ---
    /** Mayor hito de racha ya celebrado (ver ui/Milestones.kt). */
    var milestoneShown by int("milestoneShown", 0)
    var weeklyEnabled: Boolean
        get() = p.getBoolean("weeklyEnabled", true)
        set(v) { p.edit().putBoolean("weeklyEnabled", v).commit() }
    /** Lunes (día de época) de la última semana resumida. */
    var weeklyNotifiedFor: Long
        get() = p.getLong("weeklyNotifiedFor", 0L)
        set(v) { p.edit().putLong("weeklyNotifiedFor", v).commit() }

    // --- Actualizaciones ---
    /** Build de la última versión nueva encontrada (0 = ninguna), para avisar también en el widget. */
    var updateBuild by int("updateBuild", 0)
    var updateName: String
        get() = p.getString("updateName", "")!!
        set(v) { p.edit().putString("updateName", v).commit() }

    /** Versión del asistente inicial ya completada (0 = nunca). */
    var setupVersion by int("setupVersion", 0)

    fun activeKinds() = kindsFor(dailyGoal)

    /** Desplazamiento aprendido en modo dinámico, en minutos. */
    fun offset(kind: Kind) = p.getInt("${kind.key}_learned", 0)
    fun setOffset(kind: Kind, v: Int) { p.edit().putInt("${kind.key}_learned", v).commit() }

    /** Resultados de los últimos ciclos ("día:usado:resultado:lavado", separados por ';'). */
    fun outcomesRaw(kind: Kind): String = p.getString("${kind.key}_outcomes", "")!!
    fun setOutcomesRaw(kind: Kind, v: String) { p.edit().putString("${kind.key}_outcomes", v).commit() }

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
    /** Hora (minutos desde las 00:00) de la última alarma de verdad, o -1 si no se conoce. */
    var lastAlarmMin by int("lastAlarmMin", -1)
    /** Hora (minutos desde las 00:00) de la última alarma vista para ese día (1 = lunes), o -1. */
    fun alarmMinFor(dayOfWeek: Int) = p.getInt("alarmMin_$dayOfWeek", -1)
    fun setAlarmMinFor(dayOfWeek: Int, minute: Int) { p.edit().putInt("alarmMin_$dayOfWeek", minute).commit() }
    /** Tiempo mínimo entre dos registros con la etiqueta. */
    var cooldownMin by int("cooldownMin", 180)
    /** Fondo que cambia de color según la hora del día. */
    var timeTint: Boolean
        get() = p.getBoolean("timeTint", true)
        set(v) { p.edit().putBoolean("timeTint", v).commit() }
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
    /** Inicio del temporizador en curso (preparación + 2 minutos) (0 = ninguno). */
    var timerStartedAt: Long
        get() = p.getLong("timerStartedAt", 0L)
        set(v) { p.edit().putLong("timerStartedAt", v).commit() }
    /** Momento en que se pausó el temporizador en curso (0 = en marcha). */
    var timerPausedAt: Long
        get() = p.getLong("timerPausedAt", 0L)
        set(v) { p.edit().putLong("timerPausedAt", v).commit() }

    // --- Registro ---
    var methodIndex by int("method", Method.NFC.ordinal)
    var method: Method
        get() = Method.entries.getOrElse(methodIndex) { Method.NFC }
        set(v) { methodIndex = v.ordinal }

    /** El método elegido está listo para usarse (etiqueta escrita, QR guardado...). */
    fun methodReady(): Boolean = when (method) {
        Method.NFC -> tagWritten
        Method.QR -> qrSaved
        Method.BUTTON -> true
    }

    // --- Etiqueta NFC ---
    var tagToken: String?
        get() = p.getString("tagToken", null)
        set(v) { p.edit().putString("tagToken", v).commit() }
    var tagWritten: Boolean
        get() = p.getBoolean("tagWritten", false)
        set(v) { p.edit().putBoolean("tagWritten", v).commit() }

    // --- Código QR (su propia clave: invalidar uno no anula el otro) ---
    var qrToken: String?
        get() = p.getString("qrToken", null)
        set(v) { p.edit().putString("qrToken", v).commit() }
    /** El QR ya se guardó o compartió para imprimirlo. */
    var qrSaved: Boolean
        get() = p.getBoolean("qrSaved", false)
        set(v) { p.edit().putBoolean("qrSaved", v).commit() }

    fun ensureQrToken(): String = qrToken ?: UUID.randomUUID().toString().also { qrToken = it }

    var batteryAsked: Boolean
        get() = p.getBoolean("batteryAsked", false)
        set(v) { p.edit().putBoolean("batteryAsked", v).commit() }

    fun ensureToken(): String = tagToken ?: UUID.randomUUID().toString().also { tagToken = it }

    // --- Registro de lavados ---
    fun brushes(): List<Long> {
        loadOffsets()
        return p.getString("brushes", "")!!.split(',').mapNotNull { it.toLongOrNull() }.sorted()
    }

    fun addBrush(time: Long) {
        val list = (brushes() + time).sorted().takeLast(2000)
        p.edit().putString("brushes", list.joinToString(",")).commit()
        saveOffsets(mapOf(time to currentOffset(time)))
    }

    /**
     * Junta lavados que vienen de otro móvil (los que ya estaban no se repiten), con el desfase
     * horario con el que se hicieron si se conoce.
     */
    fun mergeBrushes(times: Map<Long, Int?>): Int = merge("brushes", brushes(), times)

    fun mergeRinses(times: Map<Long, Int?>): Int = merge("rinses", rinses(), times)

    private fun merge(key: String, have: List<Long>, times: Map<Long, Int?>): Int {
        val known = have.toHashSet()
        val added = times.keys.filter { known.add(it) }
        if (added.isNotEmpty()) p.edit().putString(key, (have + added).sorted().takeLast(2000).joinToString(",")).commit()
        val mine = offsets()
        saveOffsets(times.filter { (t, o) -> o != null && t !in mine }.mapValues { it.value!! })
        return added.size
    }

    // --- Husos horarios ---
    // "offsets" guarda, por la hora exacta de cada lavado o enjuague, el desfase horario (en
    // segundos) que tenía el móvil al hacerlo: "hora:segundos,...". Los anteriores a esto no lo tienen
    // y se ven con la zona actual.

    /** Desfase horario con el que se hizo [time] (o el de la zona actual para ese momento). */
    fun offsetOf(time: Long): Int = offsets()[time] ?: currentOffset(time)

    private fun currentOffset(time: Long) =
        java.time.ZoneId.systemDefault().rules.getOffset(java.time.Instant.ofEpochMilli(time)).totalSeconds

    private fun offsets(): Map<Long, Int> = p.getString("offsets", "")!!.split(',').mapNotNull {
        val (t, o) = it.split(':').takeIf { x -> x.size == 2 } ?: return@mapNotNull null
        (t.toLongOrNull() ?: return@mapNotNull null) to (o.toIntOrNull() ?: return@mapNotNull null)
    }.toMap()

    private fun saveOffsets(add: Map<Long, Int>) {
        if (add.isEmpty()) return
        val all = (offsets() + add).entries.sortedBy { it.key }.takeLast(4000)
        p.edit().putString("offsets", all.joinToString(",") { "${it.key}:${it.value}" }).commit()
        loadOffsets()
    }

    private fun loadOffsets() {
        com.jonaykb.kbteeth.ui.RecordedZones.offsets = offsets()
    }

    fun brushedSince(time: Long): Boolean = brushes().any { it >= time }

    // --- Estado de los recordatorios ---
    fun load(kind: Kind) = ReminderState(
        at = p.getLong("${kind.key}_at", 0L),
        windowStart = p.getLong("${kind.key}_windowStart", 0L),
        anchor = p.getLong("${kind.key}_anchor", 0L),
        nags = p.getInt("${kind.key}_nags", 0),
        doneFor = p.getLong("${kind.key}_doneFor", 0L),
        base = p.getLong("${kind.key}_base", 0L),
        offset = p.getInt("${kind.key}_offset", 0),
    )

    fun save(kind: Kind, s: ReminderState) {
        p.edit()
            .putLong("${kind.key}_at", s.at)
            .putLong("${kind.key}_windowStart", s.windowStart)
            .putLong("${kind.key}_anchor", s.anchor)
            .putInt("${kind.key}_nags", s.nags)
            .putLong("${kind.key}_doneFor", s.doneFor)
            .putLong("${kind.key}_base", s.base)
            .putInt("${kind.key}_offset", s.offset)
            .commit()
    }

    private fun int(key: String, default: Int) = object : ReadWriteProperty<Any?, Int> {
        override fun getValue(thisRef: Any?, property: KProperty<*>) = p.getInt(key, default)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) {
            p.edit().putInt(key, value).commit()
        }
    }
}
