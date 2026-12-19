package com.jonaykb.kbteeth

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import com.jonaykb.kbteeth.data.Method
import com.jonaykb.kbteeth.data.Store
import com.jonaykb.kbteeth.nfc.NfcTags
import com.jonaykb.kbteeth.qr.QrCodes
import com.jonaykb.kbteeth.reminders.Notifier
import com.jonaykb.kbteeth.reminders.Planner
import com.jonaykb.kbteeth.reminders.Reminders
import com.jonaykb.kbteeth.ui.AppRoot
import com.jonaykb.kbteeth.ui.TIMER_TOTAL_MS
import com.jonaykb.kbteeth.ui.Feedback
import com.jonaykb.kbteeth.ui.KbTheme
import com.jonaykb.kbteeth.ui.Overlay
import com.jonaykb.kbteeth.ui.PermissionPrompt
import com.jonaykb.kbteeth.ui.SETUP_VERSION
import com.jonaykb.kbteeth.ui.Stats
import com.jonaykb.kbteeth.ui.WriteState
import com.jonaykb.kbteeth.ui.hasNotifications
import com.jonaykb.kbteeth.ui.ignoresBattery
import com.jonaykb.kbteeth.ui.slotOf
import com.jonaykb.kbteeth.ui.today

class MainActivity : ComponentActivity() {
    /** Cambia cada vez que algo se actualiza, para que la interfaz vuelva a leer los datos. */
    private val version = mutableIntStateOf(0)
    private val themeMode = mutableIntStateOf(0)
    private val overlay = mutableStateOf<Overlay?>(null)
    /** Sube cada vez que hay que ir a la pestaña Amigos (desde una notificación). */
    private val openSocial = mutableIntStateOf(0)
    private val write = mutableStateOf(WriteState(writing = false, message = null, ok = false))
    /** Aviso explicativo antes de mandar a una pantalla de ajustes del sistema. */
    private val prompt = mutableStateOf<PermissionPrompt?>(null)
    /** Permisos ya pedidos en esta apertura de la app, para no insistir en bucle. */
    private val asked = mutableSetOf<String>()
    /** El asistente inicial está abierto (los permisos se piden dentro de él). */
    private val setup = mutableStateOf(false)
    /** Hito de racha que se enseña al cerrar la pantalla de lavado correcto. */
    private var pendingMilestone: Int? = null
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store(this)
        themeMode.intValue = store.themeMode
        setup.value = store.setupVersion < SETUP_VERSION
        Notifier.ensureChannel(this)
        Planner.replan(this)
        restoreTimer(store)
        restoreRinse(store)
        if (store.method == Method.QR) QrCodes.prepareScanner(this)
        // Al girar la pantalla o abrir desde recientes no se vuelve a procesar la misma etiqueta.
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromHistory) handleIntent(intent)

        setContent {
            val dark = when (themeMode.intValue) {
                1 -> false
                2 -> true
                else -> isSystemInDarkTheme()
            }
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            // Con el temporizador o el enjuague en marcha la pantalla no se apaga sola.
            val keepOn = overlay.value is Overlay.Timer || overlay.value is Overlay.Rinse
            LaunchedEffect(keepOn) {
                if (keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            // Se vuelve a leer al cambiar algo en Ajustes (version sube en cada refresh).
            val timeTint = remember(version.intValue) { Store(this).timeTint }
            var minute by remember { mutableIntStateOf(minuteNow()) }
            LaunchedEffect(Unit) {
                while (true) {
                    delay(60_000 - System.currentTimeMillis() % 60_000)
                    minute = minuteNow()
                }
            }
            KbTheme(dark, minute.takeIf { timeTint }) {
                AppRoot(
                    version = version.intValue,
                    overlay = overlay.value,
                    onDismissOverlay = ::dismissOverlay,
                    onTimerDone = ::finishTimer,
                    onTimerCancel = ::cancelTimer,
                    onTimerPause = ::pauseTimer,
                    onZoneChange = { newSurface ->
                        if (newSurface) Feedback.surfaceChange(this) else Feedback.zoneChange(this)
                    },
                    onStartRinse = ::startRinse,
                    onRinseDone = ::finishRinse,
                    write = write.value,
                    onStartWrite = ::startWrite,
                    onCancelWrite = ::stopWrite,
                    onChanged = ::refresh,
                    onScanQr = ::scanQr,
                    onBrushNow = ::brushNow,
                    onThemeChange = {
                        store.themeMode = it
                        themeMode.intValue = it
                        com.jonaykb.kbteeth.widget.TodayWidget.updateAll(this)
                    },
                    prompt = prompt.value,
                    onPromptAccept = ::acceptPrompt,
                    onPromptDismiss = { prompt.value = null; askNextPermission() },
                    setup = setup.value,
                    onFinishSetup = {
                        store.setupVersion = SETUP_VERSION
                        setup.value = false
                        refresh()
                        askNextPermission()
                    },
                    onRestartSetup = { setup.value = true },
                    openSocial = openSocial.intValue,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        refresh()
        if (write.value.writing) enableWriter() else enableReader()
        askNextPermission()
        com.jonaykb.kbteeth.update.Updater.onResume(this)
    }

    override fun onPause() {
        super.onPause()
        NfcAdapter.getDefaultAdapter(this)?.disableReaderMode(this)
    }

    private fun refresh() {
        Planner.replan(this)
        version.intValue++
    }

    // ---------- Registro (etiqueta NFC, código QR o botón) ----------

    private fun handleIntent(intent: Intent?) {
        val action = intent?.action ?: return
        val handled = when {
            action == NfcAdapter.ACTION_NDEF_DISCOVERED -> { onTagScanned(NfcTags.readToken(intent)); true }
            action == Intent.ACTION_VIEW && intent.data?.scheme == QrCodes.SCHEME &&
                intent.data?.host == QrCodes.FRIEND_HOST -> {
                com.jonaykb.kbteeth.social.Social.pendingFriend = QrCodes.readFriendCode(intent.dataString)
                openSocial.intValue++
                true
            }
            action == Intent.ACTION_VIEW && intent.data?.scheme == QrCodes.SCHEME -> {
                onQrScanned(QrCodes.readToken(intent.dataString)); true
            }
            // Botones de la notificación de aviso.
            action == ACTION_SCAN_QR -> { scanQr(); true }
            action == ACTION_BRUSH_NOW -> { brushNow(); true }
            // Aviso de enjuague bucal.
            action == ACTION_RINSE_NOW -> { if (overlay.value == null) startRinse(); true }
            // Avisos de amigos: se abre la pestaña Amigos.
            action == ACTION_OPEN_SOCIAL -> { openSocial.intValue++; true }
            else -> false
        }
        if (handled) setIntent(Intent(this, MainActivity::class.java))
    }

    /** Abre el escáner de QR de Play Services. */
    private fun scanQr() {
        if (overlay.value != null) return
        QrCodes.scan(
            this,
            onResult = { text -> if (text != null) onQrScanned(QrCodes.readToken(text)) },
            onError = { reject(Overlay.Invalid("Escáner no disponible", it)) },
        )
    }

    private fun onQrScanned(token: String?) {
        if (overlay.value != null) return
        val store = Store(this)
        when {
            token == null -> reject(Overlay.Invalid("Código desconocido", "Este QR no es de KB Teeth."))
            store.qrToken == null || token != store.qrToken -> reject(
                Overlay.Invalid("Código no válido", "Este QR ya no está activo. Genera uno nuevo en Ajustes.")
            )
            else -> startBrush()
        }
        refresh()
    }

    /** Modo "solo botón": se registra sin comprobar nada. */
    private fun brushNow() {
        if (overlay.value != null || Store(this).method != Method.BUTTON) return
        startBrush()
        refresh()
    }

    /**
     * Mantener el móvil sobre la etiqueta hace que Android la lea una y otra vez. Solo se atiende
     * la primera lectura: las siguientes se ignoran hasta que la etiqueta lleve [TAG_DEBOUNCE_MS]
     * sin acercarse (cada lectura ignorada reinicia la cuenta), y también mientras hay una pantalla
     * de resultado abierta.
     */
    private fun onTagScanned(token: String?) {
        val store = Store(this)
        val now = System.currentTimeMillis()
        val repeated = now - store.tagSeenAt < TAG_DEBOUNCE_MS
        store.tagSeenAt = now
        if (repeated || overlay.value != null) return

        when {
            token == null -> reject(Overlay.Invalid("Etiqueta desconocida", "Esta etiqueta no es de KB Teeth."))
            store.tagToken == null || token != store.tagToken -> reject(
                Overlay.Invalid("Etiqueta no válida", "Esta etiqueta ya no está activa. Escríbela de nuevo en Ajustes.")
            )
            else -> startBrush()
        }
        refresh()
    }

    /** Lavado comprobado: respeta la espera entre registros y arranca el temporizador si está activo. */
    private fun startBrush() {
        val store = Store(this)
        val now = System.currentTimeMillis()
        val until = Reminders.cooldownUntil(store, now)
        when {
            until != null -> reject(Overlay.Cooldown(store.brushes().last(), until))
            store.timerEnabled -> {
                store.timerStartedAt = now
                store.timerPausedAt = 0L
                Feedback.start(this)
                overlay.value = Overlay.Timer(now)
            }
            else -> record()
        }
    }

    private fun dismissOverlay() {
        val milestone = pendingMilestone
        val current = overlay.value
        // Cerrar el enjuague a medias lo cancela.
        if (current is Overlay.Rinse) Store(this).rinseStartedAt = 0L
        if ((current is Overlay.Success || current is Overlay.RinseDone) && milestone != null) {
            pendingMilestone = null
            Feedback.success(this)
            overlay.value = Overlay.Milestone(milestone)
        } else {
            overlay.value = null
        }
    }

    private fun reject(o: Overlay) {
        Feedback.reject(this)
        overlay.value = o
    }

    private fun record(timer: Boolean = false) {
        when (val r = Reminders.recordBrush(this, timer = timer)) {
            is Reminders.Result.Recorded -> {
                val store = Store(this)
                val stats = Stats.of(store)
                Feedback.success(this)
                pendingMilestone = com.jonaykb.kbteeth.ui.Milestones.claim(store, stats.streak())
                val kind = slotOf(r.time, store.dailyGoal)
                overlay.value = Overlay.Success(
                    r.time, stats.count(today()), store.dailyGoal, kind, stats.streak(),
                    rinse = store.rinseAfter(kind) && store.rinseMoment == com.jonaykb.kbteeth.data.RinseMoment.AFTER,
                )
            }
            is Reminders.Result.Cooldown -> reject(Overlay.Cooldown(r.last, r.until))
        }
        refresh()
    }

    /** Si la app se cerró con el temporizador en marcha, se retoma (o se da por terminado). */
    private fun restoreTimer(store: Store) {
        val started = store.timerStartedAt
        if (started == 0L) return
        val now = System.currentTimeMillis()
        val paused = store.timerPausedAt
        if (paused != 0L) {
            // En pausa se queda como estaba; si se abandonó hace mucho, no cuenta.
            if (now - paused < 30 * 60_000L) overlay.value = Overlay.Timer(started, paused)
            else clearTimer(store)
            return
        }
        val elapsed = now - started
        when {
            elapsed < TIMER_TOTAL_MS -> overlay.value = Overlay.Timer(started)
            elapsed < TIMER_TOTAL_MS + 10 * 60_000L -> finishTimer()
            else -> clearTimer(store)
        }
    }

    private fun clearTimer(store: Store) {
        store.timerStartedAt = 0L
        store.timerPausedAt = 0L
    }

    /** Pausa (true) o sigue (false); al seguir se corre el inicio lo que duró la pausa. */
    private fun pauseTimer(pause: Boolean) {
        val store = Store(this)
        val current = overlay.value as? Overlay.Timer ?: return
        val now = System.currentTimeMillis()
        if (pause && current.pausedAt == 0L) {
            store.timerPausedAt = now
            overlay.value = current.copy(pausedAt = now)
        } else if (!pause && current.pausedAt != 0L) {
            val started = current.startedAt + (now - current.pausedAt)
            store.timerStartedAt = started
            store.timerPausedAt = 0L
            overlay.value = Overlay.Timer(started)
        }
    }

    private fun finishTimer() {
        clearTimer(Store(this))
        record(timer = true)
    }

    private fun cancelTimer() {
        clearTimer(Store(this))
        overlay.value = null
    }

    // ---------- Enjuague bucal ----------

    private fun startRinse() {
        val store = Store(this)
        val now = System.currentTimeMillis()
        store.rinseStartedAt = now
        Feedback.start(this)
        overlay.value = Overlay.Rinse(now, store.rinseSeconds)
    }

    private fun finishRinse() {
        com.jonaykb.kbteeth.reminders.Rinse.record(this)
        Feedback.success(this)
        overlay.value = Overlay.RinseDone
        refresh()
    }

    /** Si la app se cerró con el enjuague en marcha, se retoma (o se da por hecho si acaba de terminar). */
    private fun restoreRinse(store: Store) {
        val started = store.rinseStartedAt
        if (started == 0L || overlay.value != null) return
        val elapsed = System.currentTimeMillis() - started
        val total = store.rinseSeconds * 1000L
        when {
            elapsed < total -> overlay.value = Overlay.Rinse(started, store.rinseSeconds)
            elapsed < total + 5 * 60_000L -> finishRinse()
            else -> store.rinseStartedAt = 0L
        }
    }

    // ---------- Permisos ----------

    /**
     * Pide el siguiente permiso que falte. Se llama al volver a la app (onResume), así que al
     * responder un permiso se pide el siguiente solo. Cada uno se pide una vez por apertura.
     */
    @SuppressLint("BatteryLife")
    private fun askNextPermission() {
        if (setup.value || write.value.writing || prompt.value != null || overlay.value != null) return
        val store = Store(this)
        val nfc = NfcAdapter.getDefaultAdapter(this)
        when {
            !hasNotifications(this) && asked.add("notifications") -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    prompt.value = PermissionPrompt.NOTIFICATIONS
                }
            }
            !Planner.canExact(this) && asked.add("exact") -> prompt.value = PermissionPrompt.EXACT_ALARMS
            store.method == Method.NFC && nfc != null && !nfc.isEnabled && asked.add("nfc") -> prompt.value = PermissionPrompt.NFC
            // La batería es solo recomendable: se pide una vez en la vida de la app.
            !ignoresBattery(this) && !store.batteryAsked && asked.add("battery") -> {
                store.batteryAsked = true
                startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                )
            }
        }
    }

    private fun acceptPrompt() {
        val intent = when (prompt.value) {
            PermissionPrompt.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            PermissionPrompt.EXACT_ALARMS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))
            } else null
            PermissionPrompt.NFC -> Intent(Settings.ACTION_NFC_SETTINGS)
            null -> null
        }
        prompt.value = null
        intent?.let { runCatching { startActivity(it) } }
    }

    // ---------- Escritura de la etiqueta ----------

    private fun startWrite() {
        write.value = WriteState(writing = true, message = null, ok = false)
        enableWriter()
    }

    private fun stopWrite() {
        write.value = write.value.copy(writing = false)
        enableReader()
    }

    /**
     * Con la app abierta se lee en modo lector: Android comprueba que la etiqueta sigue cerca y no
     * la vuelve a entregar hasta que se aparta.
     */
    private fun enableReader() {
        val adapter = NfcAdapter.getDefaultAdapter(this) ?: return
        val extras = Bundle().apply { putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 1_000) }
        adapter.enableReaderMode(this, { tag ->
            val token = NfcTags.readToken(tag)
            runOnUiThread { onTagScanned(token) }
        }, READER_FLAGS, extras)
    }

    private fun enableWriter() {
        val adapter = NfcAdapter.getDefaultAdapter(this) ?: run {
            write.value = WriteState(false, "Este móvil no tiene NFC.", false)
            return
        }
        adapter.enableReaderMode(this, ::onTagToWrite, READER_FLAGS, null)
    }

    private fun onTagToWrite(tag: Tag) {
        val store = Store(this)
        val result = NfcTags.write(tag, NfcTags.buildMessage(this, store.ensureToken()))
        runOnUiThread {
            write.value = result.fold(
                onSuccess = {
                    store.tagWritten = true
                    Feedback.success(this)
                    WriteState(false, "Etiqueta lista. Pégala en el baño, junto al cepillo.", true)
                },
                onFailure = {
                    Feedback.reject(this)
                    WriteState(false, "No se pudo escribir: ${it.message ?: "error desconocido"}", false)
                },
            )
            enableReader()
            version.intValue++
        }
    }

    private fun minuteNow() = java.time.LocalTime.now().let { it.hour * 60 + it.minute }

    companion object {
        /** Acciones de los botones de la notificación de aviso. */
        const val ACTION_SCAN_QR = "com.jonaykb.kbteeth.SCAN_QR"
        const val ACTION_BRUSH_NOW = "com.jonaykb.kbteeth.BRUSH_NOW"
        const val ACTION_RINSE_NOW = "com.jonaykb.kbteeth.RINSE_NOW"
        const val ACTION_OPEN_SOCIAL = "com.jonaykb.kbteeth.OPEN_SOCIAL"
        private const val TAG_DEBOUNCE_MS = 5_000L
        private const val READER_FLAGS = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V
    }
}
