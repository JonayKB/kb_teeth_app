package com.jonaykb.kbteeth.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jonaykb.kbteeth.data.Backup
import com.jonaykb.kbteeth.data.Store
import com.jonaykb.kbteeth.reminders.Planner
import com.jonaykb.kbteeth.widget.TodayWidget
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDayFmt = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale("es", "ES"))

private fun shortDay(millis: Long) = logicalDate(millis).format(shortDayFmt)

/** Exportar e importar todos los datos a un fichero JSON. */
@Composable
internal fun BackupSection(onChanged: () -> Unit, onThemeChange: (Int) -> Unit) {
    val context = LocalContext.current
    val p = Kb.colors
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var pending by remember { mutableStateOf<Backup.Snapshot?>(null) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        message = runCatching {
            context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(Backup.export(context)) }
        }.fold(
            { "Copia guardada con ${Store(context).brushes().size} lavados." to true },
            { "No se pudo guardar: ${it.message}" to false },
        )
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val text = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
            Backup.parse(text)
        }.fold({ pending = it; message = null }, { message = (it.message ?: "No se pudo leer el fichero.") to false })
    }

    Panel {
        SectionTitle(Glyphs.Archive, "Copia de seguridad")
        Text(
            "Guarda tu historial y tus ajustes en un fichero para no perderlos al cambiar de móvil. " +
                "Incluye la clave de la etiqueta, así que la del baño seguirá valiendo.",
            style = MaterialTheme.typography.bodyMedium, color = p.muted,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KbButton("Exportar", { exporter.launch("kb-teeth-${LocalDate.now()}.json") }, Modifier.weight(1f))
            GhostButton(
                "Importar",
                { importer.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                Modifier.weight(1f),
            )
        }
        message?.let { (text, ok) ->
            Text(text, style = MaterialTheme.typography.bodySmall, color = if (ok) p.accent else p.warn)
        }
    }

    pending?.let { snap ->
        val b = snap.brushes
        val range = if (b.isEmpty()) "sin lavados" else
            "${b.size} lavados, del ${shortDay(b.first())} al ${shortDay(b.last())}"
        AlertDialog(
            onDismissRequest = { pending = null },
            containerColor = p.surface,
            title = { Text("¿Sustituir tus datos?", style = MaterialTheme.typography.headlineSmall, color = p.ink) },
            text = {
                Text(
                    "La copia tiene $range. Tu historial y tus ajustes actuales se reemplazarán por los de la copia.",
                    style = MaterialTheme.typography.bodyLarge, color = p.muted,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    Backup.restore(context, snap)
                    pending = null
                    Planner.replan(context)
                    TodayWidget.updateAll(context)
                    onThemeChange(Store(context).themeMode)
                    onChanged()
                    message = "Datos importados." to true
                }) { Text("Sustituir", color = p.warn) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancelar", color = p.muted) } },
        )
    }
}
