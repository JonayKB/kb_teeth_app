package com.jonaykb.kbteeth.ui

import android.nfc.NfcAdapter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jonaykb.kbteeth.data.Method
import com.jonaykb.kbteeth.data.Store
import com.jonaykb.kbteeth.qr.QrCodes

val METHOD_TEXTS = mapOf(
    Method.NFC to "Una pegatina NFC junto al lavabo. Acercas el móvil y listo. Es lo más difícil de engañar desde la cama.",
    Method.QR to "Imprimes un código y lo pegas en el baño. Lo escaneas con la cámara al lavarte. No necesita NFC.",
    Method.BUTTON to "Pulsas un botón en la app o en el aviso. Sin comprobar nada: depende de tu palabra.",
)

fun methodGlyph(method: Method): ImageVector = when (method) {
    Method.NFC -> Glyphs.Tag
    Method.QR -> Glyphs.Qr
    Method.BUTTON -> Glyphs.Check
}

private fun select(store: Store, method: Method, context: android.content.Context, onCancelWrite: () -> Unit, onChanged: () -> Unit) {
    if (method != Method.NFC) onCancelWrite()
    if (method == Method.QR) QrCodes.prepareScanner(context)
    store.method = method
    onChanged()
}

/** Opciones grandes del asistente. La etiqueta NFC es la recomendada si el móvil la admite. */
@Composable
fun MethodChoices(store: Store, onCancelWrite: () -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    val p = Kb.colors
    val hasNfc = remember { NfcAdapter.getDefaultAdapter(context) != null }
    // Sin NFC la opción recomendada no sirve: se propone el QR.
    LaunchedEffect(hasNfc) {
        if (!hasNfc && store.method == Method.NFC) select(store, Method.QR, context, onCancelWrite, onChanged)
    }
    Method.entries.forEach { m ->
        val detail = if (m == Method.NFC && !hasNfc) "Este móvil no tiene NFC. Elige el QR." else METHOD_TEXTS.getValue(m)
        ChoiceCard(
            m.label, detail, store.method == m,
            listOf(methodGlyph(m) to if (m == Method.BUTTON) p.muted else p.accent),
            badge = if (m == Method.NFC && hasNfc) "Recomendado" else null,
        ) { if (m != Method.NFC || hasNfc) select(store, m, context, onCancelWrite, onChanged) }
    }
}

/** Lo que hay que preparar para el método elegido. */
@Composable
fun MethodSetup(
    store: Store,
    write: WriteState,
    onStartWrite: () -> Unit,
    onCancelWrite: () -> Unit,
    onChanged: () -> Unit,
) {
    when (store.method) {
        Method.NFC -> TagSection(store, write, onStartWrite, onCancelWrite, onChanged)
        Method.QR -> QrSection(store, onChanged)
        Method.BUTTON -> ButtonNote()
    }
}

/** Ajustes: selector compacto y, debajo, la preparación del método elegido. */
@Composable
fun MethodSection(
    store: Store,
    write: WriteState,
    onStartWrite: () -> Unit,
    onCancelWrite: () -> Unit,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val p = Kb.colors
    Panel {
        SectionTitle(methodGlyph(store.method), "Cómo registras")
        Segmented(listOf("NFC", "QR", "Botón"), store.method.ordinal, {
            select(store, Method.entries[it], context, onCancelWrite, onChanged)
        })
        Text(METHOD_TEXTS.getValue(store.method), style = MaterialTheme.typography.bodySmall, color = p.muted)
    }
    MethodSetup(store, write, onStartWrite, onCancelWrite, onChanged)
}

@Composable
private fun QrSection(store: Store, onChanged: () -> Unit) {
    val context = LocalContext.current
    val p = Kb.colors
    val token = store.ensureQrToken()
    Panel(color = if (store.qrSaved) p.surface else p.ink) {
        val fg = if (store.qrSaved) p.ink else p.bg
        val sub = if (store.qrSaved) p.muted else p.bg.copy(alpha = 0.7f)
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlyphBadge(Glyphs.Qr, if (store.qrSaved) p.accent else p.bg, size = 44.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Eyebrow("Código QR del baño", color = sub)
                Text(
                    if (store.qrSaved) "Guardado" else "Sin imprimir",
                    style = MaterialTheme.typography.headlineSmall,
                    color = fg,
                )
            }
        }
        QrImage(QrCodes.content(token), Modifier.fillMaxWidth(0.62f).align(Alignment.CenterHorizontally))
        Text(
            if (store.qrSaved) "Solo vale este código. No guardes fotos en el móvil: si lo escaneas desde la cama, no tiene gracia."
            else "Guárdalo o imprímelo y pégalo junto al lavabo, donde no lo veas desde la cama.",
            style = MaterialTheme.typography.bodyMedium,
            color = sub,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KbButton(
                if (store.qrSaved) "Compartir otra vez" else "Guardar o imprimir",
                {
                    runCatching { QrCodes.share(context, token) }
                    store.qrSaved = true
                    onChanged()
                },
                color = if (store.qrSaved) p.ink else p.accent,
                contentColor = if (store.qrSaved) p.bg else p.onAccent,
                glyph = Glyphs.Download,
            )
            if (store.qrSaved) {
                GhostButton("Invalidar", {
                    store.qrToken = null
                    store.qrSaved = false
                    onChanged()
                })
            }
        }
    }
}

/** QR dibujado módulo a módulo, sobre blanco para que se lea también en tema oscuro. */
@Composable
internal fun QrImage(content: String, modifier: Modifier = Modifier) {
    val matrix = remember(content) { QrCodes.matrix(content) }
    Box(
        modifier.aspectRatio(1f).clip(RoundedCornerShape(20.dp)).background(Color.White).padding(14.dp),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cell = size.minDimension / matrix.width
            for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
                // Un poco más grande que la celda para que no queden rayas entre módulos.
                if (matrix[x, y]) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.6f, cell + 0.6f))
            }
        }
    }
}

@Composable
private fun ButtonNote() {
    val p = Kb.colors
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlyphBadge(Glyphs.Check, p.accent, size = 44.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Eyebrow("Solo botón")
                Text("Nada que preparar", style = MaterialTheme.typography.headlineSmall, color = p.ink)
            }
        }
        Text(
            "Registra con el botón bajo la esfera en la pantalla de Hoy o desde el propio aviso. " +
                "Si ves que haces trampa, cámbiate a la etiqueta o al QR.",
            style = MaterialTheme.typography.bodyMedium,
            color = p.muted,
        )
    }
}
