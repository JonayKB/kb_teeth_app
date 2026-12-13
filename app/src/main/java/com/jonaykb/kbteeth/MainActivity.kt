package com.jonaykb.kbteeth

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.Build
import android.provider.Settings
import android.nfc.Tag
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.jonaykb.kbteeth.data.Store
import com.jonaykb.kbteeth.nfc.NfcTags
import com.jonaykb.kbteeth.reminders.Notifier
import com.jonaykb.kbteeth.reminders.Planner
import com.jonaykb.kbteeth.reminders.Reminders
import com.jonaykb.kbteeth.ui.AppRoot
import com.jonaykb.kbteeth.ui.KbTeethTheme
import com.jonaykb.kbteeth.ui.PermissionPrompt
import com.jonaykb.kbteeth.ui.hasNotifications
import com.jonaykb.kbteeth.ui.ignoresBattery
import com.jonaykb.kbteeth.ui.formatTime

class MainActivity : ComponentActivity() {
    /** Cambia cada vez que algo se actualiza, para que la interfaz vuelva a leer los datos. */
    private val version = mutableIntStateOf(0)
    private val scanMessage = mutableStateOf<String?>(null)
    private val writing = mutableStateOf(false)
    private val writeMessage = mutableStateOf<String?>(null)
    /** Aviso explicativo antes de mandar a una pantalla de ajustes del sistema. */
    private val prompt = mutableStateOf<PermissionPrompt?>(null)
    /** Permisos ya pedidos en esta apertura de la app, para no insistir en bucle. */
    private val asked = mutableSetOf<String>()
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifier.ensureChannel(this)
        Planner.replan(this)
        handleIntent(intent)
        setContent {
            KbTeethTheme {
                AppRoot(
                    version = version.intValue,
                    scanMessage = scanMessage.value,
                    onDismissScan = { scanMessage.value = null },
                    writing = writing.value,
                    writeMessage = writeMessage.value,
                    onStartWrite = ::startWrite,
                    onCancelWrite = ::stopWrite,
                    onChanged = ::refresh,
                    prompt = prompt.value,
                    onPromptAccept = ::acceptPrompt,
                    onPromptDismiss = { prompt.value = null; askNextPermission() },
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
        if (writing.value) enableWriter()
        askNextPermission()
    }

    override fun onPause() {
        super.onPause()
        NfcAdapter.getDefaultAdapter(this)?.disableReaderMode(this)
    }

    /**
     * Pide el siguiente permiso que falte. Se llama al volver a la app (onResume), así que al
     * responder un permiso se pide el siguiente solo. Cada uno se pide una vez por apertura.
     */
    @SuppressLint("BatteryLife")
    private fun askNextPermission() {
        if (writing.value || prompt.value != null) return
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
            nfc != null && !nfc.isEnabled && asked.add("nfc") -> prompt.value = PermissionPrompt.NFC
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

    private fun refresh() {
        Planner.replan(this)
        version.intValue++
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action != NfcAdapter.ACTION_NDEF_DISCOVERED) return
        val store = Store(this)
        val token = NfcTags.readToken(intent)
        scanMessage.value = when {
            token == null -> "❌ Esta etiqueta no es de la app."
            store.tagToken == null || token != store.tagToken ->
                "❌ Etiqueta no reconocida. Vuelve a escribirla en Ajustes."
            Reminders.recordBrush(this) -> "✅ ¡Dientes lavados! Registrado a las ${formatTime(System.currentTimeMillis())}."
            else -> "👍 Ya lo habías registrado hace un momento."
        }
        setIntent(Intent(this, MainActivity::class.java))
        refresh()
    }

    private fun startWrite() {
        writeMessage.value = null
        writing.value = true
        enableWriter()
    }

    private fun stopWrite() {
        writing.value = false
        NfcAdapter.getDefaultAdapter(this)?.disableReaderMode(this)
    }

    private fun enableWriter() {
        val adapter = NfcAdapter.getDefaultAdapter(this) ?: run {
            writeMessage.value = "Este móvil no tiene NFC."
            writing.value = false
            return
        }
        val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V
        adapter.enableReaderMode(this, ::onTagToWrite, flags, null)
    }

    private fun onTagToWrite(tag: Tag) {
        val store = Store(this)
        val result = NfcTags.write(tag, NfcTags.buildMessage(this, store.ensureToken()))
        runOnUiThread {
            writeMessage.value = result.fold(
                onSuccess = {
                    store.tagWritten = true
                    "✅ Etiqueta lista. Pégala en el baño, junto al cepillo."
                },
                onFailure = { "❌ No se pudo escribir: ${it.message ?: "error desconocido"}" },
            )
            stopWrite()
            version.intValue++
        }
    }
}
