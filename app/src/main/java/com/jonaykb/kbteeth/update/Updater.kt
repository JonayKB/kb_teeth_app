package com.jonaykb.kbteeth.update

import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.str

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import com.jonaykb.kbteeth.BuildConfig
import com.jonaykb.kbteeth.data.Store
import com.jonaykb.kbteeth.widget.TodayWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Una release publicada por GitHub Actions (`v<versionName>-build.<n>`). */
data class Release(val build: Int, val versionName: String, val notes: String, val apkUrl: String)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float) : UpdateState
    data class Installing(val release: Release) : UpdateState
    data class Failed(val message: String, val release: Release? = null) : UpdateState
}

/**
 * Busca la última release del repositorio, descarga su APK y lo instala con PackageInstaller.
 * Todas las builds se firman con la misma clave, así que Android lo acepta como actualización.
 * La primera vez el sistema pide permiso para instalar apps y confirmación; desde Android 12,
 * cuando la propia app ya es quien la instaló, las siguientes pueden no pedir nada.
 */
object Updater {
    private const val LATEST = "https://api.github.com/repos/JonayKB/kb_teeth_app/releases/latest"
    private const val CHECK_EVERY_MS = 6 * 60 * 60 * 1000L

    var state by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set

    /** 0 en compilaciones locales: entonces solo se busca a mano. */
    val installedBuild get() = BuildConfig.BUILD_NUMBER
    val installedName get() = BuildConfig.VERSION_NAME

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var lastCheck = 0L
    /** Release que esperaba el permiso de instalar apps desconocidas. */
    private var waitingPermission: Release? = null

    /** Al volver a la app: reanuda una instalación pendiente o busca si toca. */
    fun onResume(context: Context) {
        waitingPermission?.let { r ->
            if (canInstall(context)) { waitingPermission = null; install(context, r) }
            else { waitingPermission = null; state = UpdateState.Available(r) }
            return
        }
        if (installedBuild == 0) return
        if (System.currentTimeMillis() - lastCheck < CHECK_EVERY_MS) return
        check(context, manual = false)
    }

    fun check(context: Context, manual: Boolean = true) {
        val app = context.applicationContext
        if (state is UpdateState.Checking || state is UpdateState.Downloading || state is UpdateState.Installing) return
        val before = state
        if (manual) state = UpdateState.Checking
        scope.launch {
            state = try {
                val r = withContext(Dispatchers.IO) { fetchLatest() }
                lastCheck = System.currentTimeMillis()
                remember(app, r.takeIf { it.build > installedBuild })
                if (r.build > installedBuild) UpdateState.Available(r) else UpdateState.UpToDate
            } catch (e: Exception) {
                if (manual) UpdateState.Failed(str(R.string.update_check_failed, e.message ?: str(R.string.offline))) else before
            }
        }
    }

    fun install(context: Context, release: Release) {
        val app = context.applicationContext
        if (!canInstall(app)) {
            waitingPermission = release
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        if (state is UpdateState.Downloading || state is UpdateState.Installing) return
        state = UpdateState.Downloading(release, 0f)
        scope.launch {
            state = try {
                withContext(Dispatchers.IO) { downloadAndCommit(app, release) }
                UpdateState.Installing(release)
            } catch (e: Exception) {
                UpdateState.Failed(str(R.string.update_download_failed, e.message ?: str(R.string.offline)), release)
            }
        }
    }

    /** Respuesta del instalador (ver [InstallReceiver]). */
    internal fun finished(ok: Boolean, cancelled: Boolean, message: String?) {
        val r = when (val s = state) {
            is UpdateState.Installing -> s.release
            is UpdateState.Downloading -> s.release
            else -> null
        }
        state = when {
            ok -> UpdateState.UpToDate
            cancelled && r != null -> UpdateState.Available(r)
            else -> UpdateState.Failed((message?.let { str(R.string.update_install_failed_msg, it) } ?: str(R.string.update_install_failed)), r)
        }
    }

    /** Guarda la versión nueva (o que no hay) y refresca los widgets si cambia. */
    private fun remember(app: Context, release: Release?) {
        val store = Store(app)
        val build = release?.build ?: 0
        if (store.updateBuild == build) return
        store.updateBuild = build
        store.updateName = release?.versionName.orEmpty()
        TodayWidget.updateAll(app)
    }

    /** Hay una versión nueva conocida que aún no está instalada. */
    fun pending(store: Store) = store.updateBuild > installedBuild

    private fun canInstall(context: Context) = context.packageManager.canRequestPackageInstalls()

    private fun fetchLatest(): Release {
        val c = URL(LATEST).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            if (c.responseCode != 200) error("GitHub respondió ${c.responseCode}")
            val json = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val tag = json.getString("tag_name")
            val m = Regex("""^v(.+)-build\.(\d+)$""").find(tag) ?: error("etiqueta desconocida $tag")
            val assets = json.getJSONArray("assets")
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .firstOrNull { it.getString("name").endsWith(".apk") } ?: error("la release no tiene APK")
            return Release(
                build = m.groupValues[2].toInt(),
                versionName = m.groupValues[1],
                notes = if (json.isNull("body")) "" else json.optString("body").trim(),
                apkUrl = apk.getString("browser_download_url"),
            )
        } finally {
            c.disconnect()
        }
    }

    private fun downloadAndCommit(app: Context, release: Release) {
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                val c = URL(release.apkUrl).openConnection() as HttpURLConnection
                try {
                    c.connectTimeout = 15_000
                    c.readTimeout = 30_000
                    if (c.responseCode != 200) error("GitHub respondió ${c.responseCode}")
                    val total = c.contentLengthLong
                    c.inputStream.use { input ->
                        session.openWrite("kb-teeth.apk", 0, total).use { out ->
                            val buf = ByteArray(64 * 1024)
                            var done = 0L
                            var shown = 0f
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                if (total > 0) {
                                    val f = done.toFloat() / total
                                    if (f - shown >= 0.02f) { shown = f; state = UpdateState.Downloading(release, f) }
                                }
                            }
                            session.fsync(out)
                        }
                    }
                } finally {
                    c.disconnect()
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                val callback = PendingIntent.getBroadcast(app, id, Intent(app, InstallReceiver::class.java), flags)
                session.commit(callback.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }
}

/** Recibe el estado de la instalación; si el sistema pide confirmación, abre su diálogo. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ?.let { context.startActivity(it) }
            }
            PackageInstaller.STATUS_SUCCESS -> Updater.finished(ok = true, cancelled = false, message = null)
            else -> Updater.finished(
                ok = false,
                cancelled = status == PackageInstaller.STATUS_FAILURE_ABORTED,
                message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE),
            )
        }
    }
}
