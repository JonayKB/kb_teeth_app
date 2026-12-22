package com.jonaykb.kbteeth.social

import com.jonaykb.kbteeth.str

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import android.content.IntentSender
import com.google.android.gms.auth.api.identity.GetSignInIntentRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.jonaykb.kbteeth.BuildConfig
import com.jonaykb.kbteeth.MainActivity
import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.data.Backup
import com.jonaykb.kbteeth.data.Method
import com.jonaykb.kbteeth.data.Store
import com.jonaykb.kbteeth.reminders.Planner
import com.jonaykb.kbteeth.widget.TodayWidget
import kotlinx.coroutines.withContext
import com.jonaykb.kbteeth.reminders.ReminderReceiver
import com.jonaykb.kbteeth.social.Api.map
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.time.ZoneId

data class BoardEntry(
    val id: Long, val name: String, val me: Boolean, val points: Int, val completeDays: Int,
    val streak: Int, val today: Int, val goal: Int, val league: String, val lastBrushAt: Long, val nudgeable: Boolean,
)

data class Friend(val id: Long, val name: String)

data class Challenge(
    val id: Long, val opponent: Friend, val status: String, val incoming: Boolean,
    val startDay: String, val endDay: String, val daysLeft: Int,
    val myDays: Int, val theirDays: Int, val myPoints: Int, val theirPoints: Int, val result: String,
)

data class GroupMember(val id: Long, val name: String, val me: Boolean, val today: Int, val goal: Int, val done: Boolean)

data class Group(val id: Long, val name: String, val code: String, val streak: Int, val members: List<GroupMember>)

data class FeedItem(val id: Long, val name: String, val me: Boolean, val kind: String, val value: Long, val at: Long)

/**
 * Parte social, opcional. La app sigue igual sin ella: los lavados se guardan en el móvil y, si has
 * entrado con tu cuenta de Google, además se apuntan en una cola que se sube al servidor cuando hay
 * conexión. El servidor calcula puntos, rachas, retos y feed a partir de esos eventos.
 */
object Social {
    const val ACTION_POLL = "com.jonaykb.kbteeth.SOCIAL_POLL"
    private const val CHANNEL = "social"
    private const val POLL_EVERY = 15 * 60_000L
    private const val SYNC_EVERY = 5 * 60_000L
    private const val PULL_EVERY = 60 * 60_000L
    /** El servidor no acepta más de 500 eventos por petición. */
    private const val BATCH = 400
    private const val REQUEST = 20

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncLock = Mutex()

    fun signedIn(store: Store) = store.socialToken != null

    /** Código de amigo leído de un QR, pendiente de añadir al abrir la pestaña Amigos. */
    var pendingFriend by androidx.compose.runtime.mutableStateOf<String?>(null)

    // ---------- Cuenta ----------

    /**
     * Primer paso para entrar: el selector de cuentas de Google de Play Services. Se lanza desde la
     * pantalla y su resultado va a [finishSignIn].
     */
    suspend fun signInIntent(context: Context): IntentSender = suspendCancellableCoroutine { cont ->
        val request = GetSignInIntentRequest.builder()
            .setServerClientId(BuildConfig.GOOGLE_WEB_CLIENT_ID)
            .build()
        Identity.getSignInClient(context).getSignInIntent(request)
            .addOnSuccessListener { cont.resume(it.intentSender) }
            .addOnFailureListener { cont.resumeWithException(ApiError(0, googleError(it))) }
    }

    /**
     * Lee la cuenta elegida y abre sesión en el servidor. No hace nada si se canceló. Devuelve un
     * mensaje si se recuperó una copia de la cuenta.
     */
    suspend fun finishSignIn(activity: android.app.Activity, data: Intent?): String? {
        val idToken = try {
            Identity.getSignInClient(activity).getSignInCredentialFromIntent(data).googleIdToken
        } catch (e: ApiException) {
            if (e.statusCode == CommonStatusCodes.CANCELED) return null
            throw ApiError(0, googleError(e))
        } ?: throw ApiError(0, str(R.string.google_no_account))
        val res = Api.call("POST", "/v1/auth/google", null, Api.obj("idToken" to idToken))
        val store = Store(activity)
        store.socialToken = res.getString("token")
        saveUser(store, res.getJSONObject("user"))
        val restored = restoreBackup(activity)
        sync(activity.applicationContext, pull = true)
        check(activity)
        if (restored) {
            Planner.replan(activity)
            TodayWidget.updateAll(activity)
            // Tema, rutina y demás ajustes recuperados: se vuelve a pintar todo con ellos.
            withContext(Dispatchers.Main) { activity.recreate() }
        }
        return when {
            restored -> str(R.string.restored_from_account, store.brushes().size)
            else -> null
        }
    }

    /**
     * En un móvil sin historial (recién instalado), pone los ajustes guardados en la cuenta. Si ya hay
     * lavados no se toca nada: solo se juntan los de la cuenta con los del móvil (ver [pull]).
     */
    private suspend fun restoreBackup(context: Context): Boolean {
        val store = Store(context)
        if (store.brushes().isNotEmpty()) return false
        val data = runCatching { req(context, "GET", "/v1/backup").optString("data") }.getOrNull()
        if (data.isNullOrBlank() || data == "null") return false
        val snap = runCatching { Backup.parse(data) }.getOrNull() ?: return false
        Backup.restore(context, snap)
        // Lo recuperado ya está en el servidor: no hace falta volver a subirlo.
        store.socialBackfilled = true
        store.socialBackupHash = backupHash(data)
        return true
    }

    private fun googleError(e: Exception): String = when ((e as? ApiException)?.statusCode) {
        CommonStatusCodes.NETWORK_ERROR -> str(R.string.google_offline)
        CommonStatusCodes.DEVELOPER_ERROR -> str(R.string.google_not_authorized)
        else -> str(R.string.google_failed)
    }

    suspend fun signOut(context: Context) {
        val store = Store(context)
        runCatching { Api.call("POST", "/v1/logout", store.socialToken) }
        clearLocal(context)
    }

    suspend fun deleteAccount(context: Context) {
        Api.call("DELETE", "/v1/me", Store(context).socialToken)
        clearLocal(context)
    }

    private suspend fun clearLocal(context: Context) {
        val store = Store(context)
        store.socialToken = null
        store.socialOutbox = "[]"
        store.socialSeenInvites = ""
        store.socialLastSync = 0L
        store.socialLastPull = 0L
        store.socialBackfilled = false
        store.socialBackupHash = ""
        runCatching { Identity.getSignInClient(context).signOut() }
        check(context)
    }

    suspend fun updateProfile(context: Context, name: String? = null, shareTimes: Boolean? = null) {
        val body = JSONObject()
        name?.let { body.put("name", it) }
        shareTimes?.let { body.put("shareTimes", it) }
        saveUser(Store(context), req(context, "PUT", "/v1/me", body))
    }

    private fun saveUser(store: Store, u: JSONObject) {
        store.socialName = u.optString("name")
        store.socialCode = u.optString("code")
        store.socialShareTimes = u.optBoolean("shareTimes")
    }

    // ---------- Cola de eventos y sincronización ----------

    fun methodName(m: Method) = when (m) {
        Method.NFC -> "nfc"
        Method.QR -> "qr"
        Method.BUTTON -> "button"
    }

    /** Apunta un lavado o enjuague para subirlo (solo si has entrado). */
    fun record(context: Context, type: String, time: Long, timer: Boolean = false, method: String? = null) {
        val store = Store(context)
        if (!signedIn(store)) return
        enqueue(store, type, time, method ?: methodName(store.method), timer)
        syncSoon(context, force = true)
    }

    @Synchronized
    private fun enqueue(store: Store, type: String, time: Long, method: String, timer: Boolean) =
        enqueueAll(store, listOf(event(store, type, time, method, timer)))

    /** Evento para el servidor, con el desfase horario con el que se hizo (para contarlo en su día). */
    private fun event(store: Store, type: String, time: Long, method: String, timer: Boolean) = Api.obj(
        "id" to "${type.first()}$time", "type" to type, "at" to time, "method" to method, "timer" to timer,
        "offset" to store.offsetOf(time),
    )

    @Synchronized
    private fun enqueueAll(store: Store, events: List<JSONObject>) {
        val list = JSONArray(store.socialOutbox)
        val ids = (0 until list.length()).map { list.getJSONObject(it).optString("id") }.toHashSet()
        events.filter { ids.add(it.getString("id")) }.forEach { list.put(it) }
        store.socialOutbox = list.toString()
    }

    /** Sube la cola y mira la bandeja, como mucho cada pocos minutos (o ya, con [force]). */
    fun syncSoon(context: Context, force: Boolean = false, onDone: (() -> Unit)? = null) {
        val app = context.applicationContext
        val store = Store(app)
        if (!Api.configured || !signedIn(store) ||
            (!force && System.currentTimeMillis() - store.socialLastSync < SYNC_EVERY)
        ) {
            onDone?.invoke()
            return
        }
        scope.launch {
            runCatching { sync(app) }
            onDone?.invoke()
        }
    }

    private suspend fun sync(context: Context, pull: Boolean = false) = syncLock.withLock {
        val store = Store(context)
        if (!signedIn(store)) return@withLock
        store.socialLastSync = System.currentTimeMillis()
        req(
            context, "PUT", "/v1/me",
            Api.obj("goal" to store.dailyGoal, "tz" to ZoneId.systemDefault().id, "jokers" to store.jokerEnabled),
        )
        upload(context)
        if (pull || !store.socialBackfilled || System.currentTimeMillis() - store.socialLastPull >= PULL_EVERY) {
            // Un servidor antiguo no tiene la lista de eventos: entonces solo se sigue como antes.
            runCatching { pull(context) }
        }
        runCatching { pushBackup(context) }
        inbox(context, req(context, "GET", "/v1/inbox"))
    }

    /** Sube la cola de eventos, en tandas. */
    private suspend fun upload(context: Context) {
        val store = Store(context)
        JSONArray(store.socialOutbox).map { it }.chunked(BATCH).forEach { batch ->
            val res = req(context, "POST", "/v1/events", Api.obj("events" to JSONArray(batch)))
            val done = res.optJSONArray("accepted")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty()
            synchronized(this) {
                val now = JSONArray(store.socialOutbox)
                val left = JSONArray()
                (0 until now.length()).map { now.getJSONObject(it) }.filter { it.optString("id") !in done }.forEach { left.put(it) }
                store.socialOutbox = left.toString()
            }
        }
    }

    /**
     * Trae los lavados y enjuagues de la cuenta (por ejemplo, de otro móvil) y los junta con los de aquí.
     * La primera vez, además, sube lo del móvil que la cuenta aún no tiene: así cuenta la racha entera
     * y la cuenta sirve de copia de seguridad (los ids no se repiten, no se duplica nada).
     */
    private suspend fun pull(context: Context) {
        val store = Store(context)
        val events = req(context, "GET", "/v1/events").optJSONArray("events")?.map { it }.orEmpty()
        store.socialLastPull = System.currentTimeMillis()
        fun of(type: String) = events.filter { it.optString("type") == type }
            .associate { it.getLong("at") to (if (it.isNull("offset")) null else it.optInt("offset")) }
        val brushes = of("brush")
        val rinses = of("rinse")
        if (!store.socialBackfilled) {
            val haveB = brushes.keys
            val haveR = rinses.keys
            val method = methodName(store.method)
            enqueueAll(
                store,
                store.brushes().filter { it !in haveB }.map { event(store, "brush", it, method, false) } +
                    store.rinses().filter { it !in haveR }.map { event(store, "rinse", it, "", false) },
            )
            upload(context)
            store.socialBackfilled = true
        }
        val added = store.mergeBrushes(brushes) + store.mergeRinses(rinses)
        if (added > 0) {
            Planner.replan(context)
            TodayWidget.updateAll(context)
            changes.intValue++
        }
    }

    /** Guarda los ajustes en la cuenta, solo si han cambiado desde la última vez. */
    private suspend fun pushBackup(context: Context) {
        val store = Store(context)
        // Un móvil sin historial no pisa la copia buena de la cuenta (p. ej. si no se pudo recuperar al entrar).
        if (store.brushes().isEmpty()) return
        val data = Backup.export(context)
        val hash = backupHash(data)
        if (hash == store.socialBackupHash) return
        req(context, "PUT", "/v1/backup", JSONObject(data))
        store.socialBackupHash = hash
    }

    /** Huella de la copia sin la fecha de exportación (que cambia cada vez). */
    private fun backupHash(data: String): String =
        runCatching { JSONObject(data).optJSONObject("prefs")?.toString().orEmpty().hashCode().toString() }.getOrDefault("")

    /** Sube cada vez que llegan lavados de la cuenta, para que las pantallas se vuelvan a leer. */
    val changes = androidx.compose.runtime.mutableIntStateOf(0)

    /** Llamada con sesión; si el servidor ya no la reconoce, se sale. */
    private suspend fun req(context: Context, method: String, path: String, body: Any? = null): JSONObject {
        val store = Store(context)
        try {
            return Api.call(method, path, store.socialToken ?: throw ApiError(401, str(R.string.no_session)), body)
        } catch (e: ApiError) {
            if (e.code == 401) store.socialToken = null
            throw e
        }
    }

    /** Se llama en cada recálculo de avisos: programa la consulta periódica de la bandeja. */
    fun check(context: Context, sync: Boolean = true) {
        val store = Store(context)
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            context, REQUEST, Intent(context, ReminderReceiver::class.java).setAction(ACTION_POLL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (!Api.configured || !signedIn(store)) {
            am.cancel(pi)
            return
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + POLL_EVERY, pi)
        if (sync) syncSoon(context)
    }

    // ---------- Notificaciones (empujones y retos) ----------

    private fun inbox(context: Context, res: JSONObject) {
        val store = Store(context)
        res.optJSONArray("nudges")?.map { it }?.forEach { n ->
            notify(
                context, 400 + (n.getLong("id") % 50).toInt(),
                str(R.string.nudge_title, n.getString("from")),
                str(R.string.nudge_text),
            )
        }
        val seen = store.socialSeenInvites.split(',').filter { it.isNotBlank() }.toMutableSet()
        val invites = res.optJSONArray("invites")?.map { it }.orEmpty()
        invites.filter { it.getLong("id").toString() !in seen }.forEach { i ->
            notify(
                context, 450 + (i.getLong("id") % 50).toInt(),
                str(R.string.invite_notif_title, i.getString("from")),
                str(R.string.invite_notif_text),
            )
        }
        // Solo se recuerdan los que siguen pendientes, para que la lista no crezca.
        store.socialSeenInvites = invites.joinToString(",") { it.getLong("id").toString() }
    }

    private fun notify(context: Context, id: Int, title: String, text: String) {
        val nmc = NotificationManagerCompat.from(context)
        if (!nmc.areNotificationsEnabled()) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, str(R.string.social_title), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = str(R.string.channel_social_text)
            }
        )
        val open = PendingIntent.getActivity(
            context, REQUEST + 1,
            Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_SOCIAL)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            nmc.notify(id, n)
        } catch (_: SecurityException) {
        }
    }

    // ---------- Lo que enseña la pestaña Amigos ----------

    suspend fun board(context: Context, month: Boolean): List<BoardEntry> =
        req(context, "GET", "/v1/board?period=${if (month) "month" else "week"}").getJSONArray("entries").map {
            BoardEntry(
                it.getLong("id"), it.getString("name"), it.optBoolean("me"), it.optInt("points"),
                it.optInt("completeDays"), it.optInt("streak"), it.optInt("today"), it.optInt("goal", 2),
                it.optString("league"), it.optLong("lastBrushAt"), it.optBoolean("nudgeable"),
            )
        }

    suspend fun friends(context: Context): List<Friend> {
        val res = req(context, "GET", "/v1/friends")
        Store(context).socialCode = res.optString("code")
        return res.getJSONArray("friends").map { Friend(it.getLong("id"), it.getString("name")) }
    }

    suspend fun addFriend(context: Context, code: String): Friend =
        req(context, "POST", "/v1/friends", Api.obj("code" to code)).let { Friend(it.getLong("id"), it.getString("name")) }

    suspend fun removeFriend(context: Context, id: Long) { req(context, "DELETE", "/v1/friends/$id") }

    suspend fun nudge(context: Context, id: Long) { req(context, "POST", "/v1/nudges", Api.obj("friendId" to id)) }

    suspend fun challenges(context: Context): List<Challenge> =
        req(context, "GET", "/v1/challenges").getJSONArray("challenges").map {
            val op = it.getJSONObject("opponent")
            Challenge(
                it.getLong("id"), Friend(op.getLong("id"), op.getString("name")), it.getString("status"),
                it.optBoolean("incoming"), it.optString("startDay"), it.optString("endDay"), it.optInt("daysLeft"),
                it.optInt("myDays"), it.optInt("theirDays"), it.optInt("myPoints"), it.optInt("theirPoints"),
                it.optString("result"),
            )
        }

    suspend fun challenge(context: Context, friendId: Long) {
        req(context, "POST", "/v1/challenges", Api.obj("friendId" to friendId))
    }

    suspend fun answer(context: Context, id: Long, accept: Boolean) {
        req(context, "POST", "/v1/challenges/$id/${if (accept) "accept" else "decline"}")
    }

    suspend fun groups(context: Context): List<Group> =
        req(context, "GET", "/v1/groups").getJSONArray("groups").map { g ->
            Group(
                g.getLong("id"), g.getString("name"), g.getString("code"), g.optInt("streak"),
                g.getJSONArray("members").map {
                    GroupMember(
                        it.getLong("id"), it.getString("name"), it.optBoolean("me"),
                        it.optInt("today"), it.optInt("goal", 2), it.optBoolean("done"),
                    )
                },
            )
        }

    suspend fun createGroup(context: Context, name: String) { req(context, "POST", "/v1/groups", Api.obj("name" to name)) }

    suspend fun joinGroup(context: Context, code: String) { req(context, "POST", "/v1/groups/join", Api.obj("code" to code)) }

    suspend fun leaveGroup(context: Context, id: Long) { req(context, "DELETE", "/v1/groups/$id") }

    suspend fun feed(context: Context): List<FeedItem> =
        req(context, "GET", "/v1/feed").getJSONArray("items").map {
            FeedItem(
                it.getLong("id"), it.getString("name"), it.optBoolean("me"), it.getString("kind"),
                it.optLong("value"), it.getLong("at"),
            )
        }
}
