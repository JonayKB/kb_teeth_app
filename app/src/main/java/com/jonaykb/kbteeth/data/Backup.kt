package com.jonaykb.kbteeth.data

import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.str

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Copia de seguridad de todo lo que guarda [Store] en un JSON, para no perder el historial al
 * reinstalar o cambiar de móvil. Incluye la clave de la etiqueta: la misma etiqueta del baño
 * sigue valiendo en el móvil nuevo.
 *
 * No se copian los datos que solo tienen sentido en este móvil o en este momento (avisos en curso,
 * temporizador, corrección de alarma de Xiaomi, asistente inicial...): al importar se conservan
 * los que ya había.
 */
object Backup {
    private const val APP = "kbteeth"
    private const val FORMAT = 1

    private val LOCAL_KEYS = setOf(
        "timerStartedAt", "tagSeenAt", "alarmRaw", "alarmReal", "alarmFixMin", "lastAlarmMin",
        "batteryAsked", "setupVersion", "weeklyNotifiedFor", "rinseDueAt", "rinseNotifiedFor",
        "rinseStartedAt",
    )
    /** Estado de los recordatorios en curso de cada momento del día (ver [Store.save]). */
    private val LOCAL_SUFFIXES = listOf("_at", "_windowStart", "_anchor", "_nags", "_doneFor", "_base", "_offset")

    private fun isLocal(key: String) = key in LOCAL_KEYS || key.startsWith("alarmMin_") || key.startsWith("social") ||
        Kind.entries.any { k -> LOCAL_SUFFIXES.any { key == "${k.key}$it" } }

    /** Lo que se leyó de un fichero, antes de aplicarlo. */
    class Snapshot internal constructor(internal val values: Map<String, Any>) {
        val brushes: List<Long> =
            (values["brushes"] as? String).orEmpty().split(',').mapNotNull { it.toLongOrNull() }.sorted()
    }

    fun export(context: Context): String {
        val prefs = JSONObject()
        Store.prefs(context).all.forEach { (key, value) ->
            if (value == null || isLocal(key)) return@forEach
            val (type, v) = when (value) {
                is Int -> "int" to value
                is Long -> "long" to value
                is Boolean -> "bool" to value
                is Float -> "float" to value.toDouble()
                is String -> "string" to value
                is Set<*> -> "set" to JSONArray(value.map { it.toString() })
                else -> return@forEach
            }
            prefs.put(key, JSONObject().put("type", type).put("value", v))
        }
        return JSONObject()
            .put("app", APP)
            .put("format", FORMAT)
            .put("exportedAt", System.currentTimeMillis())
            .put("prefs", prefs)
            .toString(2)
    }

    /** Lee y comprueba un fichero; lanza una excepción con un mensaje legible si no vale. */
    fun parse(text: String): Snapshot {
        val json = try { JSONObject(text) } catch (_: Exception) { error(str(R.string.backup_not_ours)) }
        if (json.optString("app") != APP) error(str(R.string.backup_not_ours))
        if (json.optInt("format", 0) > FORMAT) error(str(R.string.backup_newer))
        val prefs = json.optJSONObject("prefs") ?: error(str(R.string.backup_empty_file))
        val values = mutableMapOf<String, Any>()
        prefs.keys().forEach { key ->
            if (isLocal(key)) return@forEach
            val entry = prefs.getJSONObject(key)
            values[key] = when (entry.getString("type")) {
                "int" -> entry.getInt("value")
                "long" -> entry.getLong("value")
                "bool" -> entry.getBoolean("value")
                "float" -> entry.getDouble("value").toFloat()
                "string" -> entry.getString("value")
                "set" -> entry.getJSONArray("value").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
                else -> return@forEach
            }
        }
        return Snapshot(values)
    }

    /** Sustituye los datos actuales por los de la copia (salvo los propios de este móvil). */
    fun restore(context: Context, snapshot: Snapshot) {
        val p = Store.prefs(context)
        val e = p.edit()
        p.all.keys.filterNot(::isLocal).forEach { e.remove(it) }
        snapshot.values.forEach { (key, v) ->
            @Suppress("UNCHECKED_CAST")
            when (v) {
                is Int -> e.putInt(key, v)
                is Long -> e.putLong(key, v)
                is Boolean -> e.putBoolean(key, v)
                is Float -> e.putFloat(key, v)
                is String -> e.putString(key, v)
                is Set<*> -> e.putStringSet(key, v as Set<String>)
            }
        }
        e.commit()
    }
}
