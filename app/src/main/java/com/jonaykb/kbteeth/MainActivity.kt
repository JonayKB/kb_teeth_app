package com.jonaykb.kbteeth

import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.jonaykb.kbteeth.data.Store
import com.jonaykb.kbteeth.nfc.NfcTags
import com.jonaykb.kbteeth.reminders.Notifier
import com.jonaykb.kbteeth.reminders.Planner
import com.jonaykb.kbteeth.reminders.Reminders
import com.jonaykb.kbteeth.ui.AppRoot
import com.jonaykb.kbteeth.ui.KbTeethTheme
import com.jonaykb.kbteeth.ui.formatTime

class MainActivity : ComponentActivity() {
    /** Cambia cada vez que algo se actualiza, para que la interfaz vuelva a leer los datos. */
    private val version = mutableIntStateOf(0)
    private val scanMessage = mutableStateOf<String?>(null)
    private val writing = mutableStateOf(false)
    private val writeMessage = mutableStateOf<String?>(null)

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
    }

    override fun onPause() {
        super.onPause()
        NfcAdapter.getDefaultAdapter(this)?.disableReaderMode(this)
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
