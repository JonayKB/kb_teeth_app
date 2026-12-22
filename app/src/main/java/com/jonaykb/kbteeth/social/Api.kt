package com.jonaykb.kbteeth.social

import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.str

import com.jonaykb.kbteeth.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Fallo de la API con el mensaje que da el servidor (ya pensado para enseñarlo). */
class ApiError(val code: Int, message: String) : Exception(message)

/** Cliente mínimo del backend (backend/): JSON sobre HTTPS con HttpURLConnection. */
object Api {
    val configured get() = BuildConfig.SOCIAL_API_URL.isNotBlank() && BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()

    suspend fun call(method: String, path: String, token: String?, body: Any? = null): JSONObject =
        withContext(Dispatchers.IO) {
            val conn = URL(BuildConfig.SOCIAL_API_URL.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = method
                conn.connectTimeout = 10_000
                conn.readTimeout = 15_000
                conn.setRequestProperty("Accept", "application/json")
                token?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                val code = conn.responseCode
                val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                val json = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
                if (code !in 200..299) {
                    throw ApiError(code, errorText(json.optString("code"), code) ?: json.optString("error").ifBlank { str(R.string.server_error, code) })
                }
                json
            } catch (e: java.io.IOException) {
                throw ApiError(0, str(R.string.server_offline))
            } finally {
                conn.disconnect()
            }
        }

    // El servidor manda un código fijo por error (backend/errors.go) y aquí se elige el texto en el idioma
    // del móvil. Sin código (servidor antiguo) se usa su texto en español.
    private fun errorText(code: String, status: Int): String? = when (code) {
        "" -> null
        "google_failed" -> str(R.string.google_failed)
        "bad_session" -> str(R.string.no_session)
        "bad_backup" -> str(R.string.api_error_bad_backup)
        "no_user" -> str(R.string.api_error_no_user)
        "own_code" -> str(R.string.api_error_own_code)
        "group_name" -> str(R.string.api_error_group_name)
        "no_group" -> str(R.string.api_error_no_group)
        "group_full" -> str(R.string.api_error_group_full)
        "challenge_not_friend" -> str(R.string.api_error_challenge_not_friend)
        "challenge_exists" -> str(R.string.api_error_challenge_exists)
        "challenge_not_pending" -> str(R.string.api_error_challenge_not_pending)
        "nudge_not_friend" -> str(R.string.api_error_nudge_not_friend)
        "nudge_done" -> str(R.string.api_error_nudge_done)
        "nudge_already" -> str(R.string.api_error_nudge_already)
        else -> str(R.string.server_error, status)
    }

    fun obj(vararg pairs: Pair<String, Any?>) = JSONObject().apply { pairs.forEach { (k, v) -> put(k, v) } }

    inline fun <T> JSONArray.map(f: (JSONObject) -> T): List<T> = (0 until length()).map { f(getJSONObject(it)) }
}
