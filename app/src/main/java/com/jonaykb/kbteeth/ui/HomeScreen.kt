package com.jonaykb.kbteeth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jonaykb.kbteeth.data.Kind
import com.jonaykb.kbteeth.data.Store
import com.jonaykb.kbteeth.reminders.Planner
import java.time.LocalDate

@Composable
fun HomeScreen(
    version: Int,
    scanMessage: String?,
    onDismissScan: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    @Suppress("UNUSED_EXPRESSION") version // releer al cambiar
    val store = Store(context)
    val today = store.brushes().filter { dateOf(it) == LocalDate.now() }
    val wake = Planner.nextWake(context, store)
    val morning = store.load(Kind.MORNING)
    val night = store.load(Kind.NIGHT)
    val missing = missingSetup(context, store)

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("🦷 KB Teeth", style = MaterialTheme.typography.headlineMedium)

        if (scanMessage != null) {
            SectionCard("Etiqueta", container = MaterialTheme.colorScheme.primaryContainer) {
                Text(scanMessage, style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onDismissScan) { Text("Vale") }
            }
        }

        if (missing.isNotEmpty()) {
            SectionCard("Falta configurar", container = MaterialTheme.colorScheme.errorContainer) {
                missing.forEach { Text("• $it") }
                Button(onClick = onOpenSettings) { Text("Ir a Ajustes") }
            }
        }

        SectionCard("Hoy") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${today.size}/2",
                    style = MaterialTheme.typography.displayMedium,
                    modifier = Modifier.padding(end = 16.dp),
                )
                Column {
                    if (today.isEmpty()) Text("Aún no te has lavado los dientes hoy.")
                    today.forEach { Text("✅ ${formatTime(it)}") }
                }
            }
        }

        SectionCard("Próximos avisos") {
            Text(
                if (wake.fromAlarm) "⏰ Tu próxima alarma: ${whenLabel(wake.time)}"
                else "⏰ No hay alarma próxima; uso tu hora por defecto: ${whenLabel(wake.time)}"
            )
            Text("☀️ Mañana: ${reminderLabel(morning.at, morning.nags)}")
            Text("🌙 Noche: ${reminderLabel(night.at, night.nags)}")
            Text("🛏️ Hora de dormir recomendada: ${whenLabel(Planner.bedtimeFor(store, wake.time))}")
        }

        Text(
            "Para registrar un lavado, acerca el móvil a la etiqueta NFC del baño.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun reminderLabel(at: Long, nags: Int) = when {
    at == 0L -> "hecho ✅"
    nags > 0 -> "insistiendo (${nags} avisos), el siguiente ${whenLabel(at)}"
    else -> "aviso ${whenLabel(at)}"
}
