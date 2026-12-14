package com.jonaykb.kbteeth.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** Permisos que se dan en una pantalla de ajustes del sistema: antes se explica por qué. */
enum class PermissionPrompt(val title: String, val text: String) {
    NOTIFICATIONS("Notificaciones", "Necesito poder enviarte notificaciones para avisarte de lavarte los dientes."),
    EXACT_ALARMS("Alarmas y recordatorios", "Activa \"Alarmas y recordatorios\" para que los avisos lleguen a su hora exacta."),
    NFC("Activar NFC", "El NFC está apagado. Actívalo para poder registrar los lavados con la etiqueta del baño."),
}

private enum class Tab(val label: String, val glyph: () -> ImageVector) {
    HOME("Hoy", { Glyphs.Dial }),
    HISTORY("Historial", { Glyphs.Calendar }),
    SETTINGS("Ajustes", { Glyphs.Sliders }),
}

/** Estado de la escritura de la etiqueta NFC. */
data class WriteState(val writing: Boolean, val message: String?, val ok: Boolean)

@Composable
fun AppRoot(
    version: Int,
    overlay: Overlay?,
    onDismissOverlay: () -> Unit,
    onTimerDone: () -> Unit,
    onTimerCancel: () -> Unit,
    onZoneChange: (Boolean) -> Unit,
    write: WriteState,
    onStartWrite: () -> Unit,
    onCancelWrite: () -> Unit,
    onChanged: () -> Unit,
    onThemeChange: (Int) -> Unit,
    prompt: PermissionPrompt?,
    onPromptAccept: () -> Unit,
    onPromptDismiss: () -> Unit,
    setup: Boolean,
    onFinishSetup: () -> Unit,
    onRestartSetup: () -> Unit,
) {
    val p = Kb.colors
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }

    if (prompt != null) {
        AlertDialog(
            onDismissRequest = onPromptDismiss,
            containerColor = p.surface,
            title = { Text(prompt.title, style = MaterialTheme.typography.headlineSmall, color = p.ink) },
            text = { Text(prompt.text, style = MaterialTheme.typography.bodyLarge, color = p.muted) },
            confirmButton = { TextButton(onClick = onPromptAccept) { Text("Abrir ajustes", color = p.accent) } },
            dismissButton = { TextButton(onClick = onPromptDismiss) { Text("Ahora no", color = p.muted) } },
        )
    }

    Box(Modifier.fillMaxSize().background(p.bg)) {
        // El contenido ocupa toda la pantalla y la barra flota encima, sin fondo detrás.
        if (setup) {
            SetupScreen(version, write, onStartWrite, onCancelWrite, onChanged, onThemeChange, onFinishSetup)
        } else Box(Modifier.fillMaxSize().statusBarsPadding()) {
            when (tab) {
                Tab.HOME -> HomeScreen(version, onOpenSettings = { tab = Tab.SETTINGS }, onChanged = onChanged)
                Tab.HISTORY -> HistoryScreen(version)
                Tab.SETTINGS -> SettingsScreen(version, write, onStartWrite, onCancelWrite, onChanged, onThemeChange, onRestartSetup)
            }
            Box(Modifier.align(Alignment.BottomCenter)) { BottomBar(tab) { tab = it } }
        }
        OverlayHost(overlay, onDismissOverlay, onTimerDone, onTimerCancel, onZoneChange)
    }
}

@Composable
private fun BottomBar(selected: Tab, onSelect: (Tab) -> Unit) {
    val p = Kb.colors
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp)
            .shadow(18.dp, RoundedCornerShape(32.dp), ambientColor = Color.Black, spotColor = Color.Black)
            .clip(RoundedCornerShape(32.dp)).background(p.surface).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Tab.entries.forEach { t ->
            val active = t == selected
            val bg by animateColorAsState(if (active) p.ink else Color.Transparent, label = "tabBg")
            val fg by animateColorAsState(if (active) p.bg else p.muted, label = "tabFg")
            Row(
                Modifier.weight(1f).clip(CircleShape).background(bg)
                    .clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(t) }
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(t.glyph(), null, tint = fg, modifier = Modifier.size(20.dp))
                if (active) {
                    Text(t.label, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium, color = fg)
                }
            }
        }
    }
}

/** Hueco al final de cada pantalla para que la barra flotante no tape el último contenido. */
@Composable
fun BottomBarSpace() {
    androidx.compose.foundation.layout.Spacer(Modifier.navigationBarsPadding().padding(bottom = 96.dp))
}
