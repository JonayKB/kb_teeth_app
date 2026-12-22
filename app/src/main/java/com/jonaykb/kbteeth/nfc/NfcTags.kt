package com.jonaykb.kbteeth.nfc

import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.str

import android.content.Context
import android.content.Intent
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import androidx.core.content.IntentCompat

/**
 * Formato de la etiqueta del baño: un registro externo `jonaykb.github.io:brush` con un código secreto
 * (solo vale la etiqueta escrita por esta app) y un registro AAR para que abra la app aunque esté cerrada.
 */
object NfcTags {
    private const val DOMAIN = "jonaykb.github.io"
    private const val TYPE = "brush"
    private const val FULL_TYPE = "$DOMAIN:$TYPE"

    fun buildMessage(context: Context, token: String) = NdefMessage(
        arrayOf(
            NdefRecord.createExternal(DOMAIN, TYPE, token.toByteArray(Charsets.UTF_8)),
            NdefRecord.createApplicationRecord(context.packageName),
        )
    )

    /** Código leído de un intent NDEF_DISCOVERED, o null si no es una etiqueta de la app. */
    fun readToken(intent: Intent): String? {
        val messages = IntentCompat.getParcelableArrayExtra(
            intent, NfcAdapter.EXTRA_NDEF_MESSAGES, NdefMessage::class.java
        ) ?: return null
        return messages.filterIsInstance<NdefMessage>().firstNotNullOfOrNull { readToken(it) }
    }

    fun readToken(message: NdefMessage): String? = message.records
        .firstOrNull { it.tnf == NdefRecord.TNF_EXTERNAL_TYPE && String(it.type, Charsets.US_ASCII) == FULL_TYPE }
        ?.let { String(it.payload, Charsets.UTF_8) }

    /** Lee el código directamente de una etiqueta (modo lector). */
    fun readToken(tag: Tag): String? = runCatching {
        Ndef.get(tag)?.cachedNdefMessage?.let { readToken(it) }
    }.getOrNull()

    /** Escribe [message] en la etiqueta. Se llama fuera del hilo principal. */
    fun write(tag: Tag, message: NdefMessage): Result<Unit> = runCatching {
        val ndef = Ndef.get(tag)
        if (ndef != null) {
            ndef.use {
                it.connect()
                require(it.isWritable) { str(R.string.nfc_locked) }
                require(it.maxSize >= message.byteArrayLength) { str(R.string.nfc_small) }
                it.writeNdefMessage(message)
            }
            return@runCatching
        }
        val formatable = NdefFormatable.get(tag) ?: error(str(R.string.nfc_incompatible))
        formatable.use {
            it.connect()
            it.format(message)
        }
    }
}
