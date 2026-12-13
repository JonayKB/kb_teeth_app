package com.jonaykb.kbteeth.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector

/** Permisos que se dan en una pantalla de ajustes del sistema: antes se explica por qué. */
enum class PermissionPrompt(val title: String, val text: String) {
    NOTIFICATIONS("Notificaciones", "Necesito poder enviarte notificaciones para avisarte de lavarte los dientes."),
    EXACT_ALARMS("Alarmas y recordatorios", "Activa \"Alarmas y recordatorios\" para que los avisos lleguen a su hora exacta."),
    NFC("Activar NFC", "El NFC está apagado. Actívalo para poder registrar los lavados con la etiqueta del baño."),
}

private enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Inicio", Icons.Filled.Home),
    HISTORY("Historial", Icons.Filled.DateRange),
    SETTINGS("Ajustes", Icons.Filled.Settings),
}

@Composable
fun AppRoot(
    version: Int,
    scanMessage: String?,
    onDismissScan: () -> Unit,
    writing: Boolean,
    writeMessage: String?,
    onStartWrite: () -> Unit,
    onCancelWrite: () -> Unit,
    onChanged: () -> Unit,
    prompt: PermissionPrompt?,
    onPromptAccept: () -> Unit,
    onPromptDismiss: () -> Unit,
) {
    if (prompt != null) {
        AlertDialog(
            onDismissRequest = onPromptDismiss,
            title = { Text(prompt.title) },
            text = { Text(prompt.text) },
            confirmButton = { TextButton(onClick = onPromptAccept) { Text("Abrir ajustes") } },
            dismissButton = { TextButton(onClick = onPromptDismiss) { Text("Ahora no") } },
        )
    }
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach {
                    NavigationBarItem(
                        selected = tab == it,
                        onClick = { tab = it },
                        icon = { Icon(it.icon, contentDescription = null) },
                        label = { Text(it.label) },
                    )
                }
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (tab) {
            Tab.HOME -> HomeScreen(version, scanMessage, onDismissScan, { tab = Tab.SETTINGS }, modifier)
            Tab.HISTORY -> HistoryScreen(version, modifier)
            Tab.SETTINGS -> SettingsScreen(
                version, writing, writeMessage, onStartWrite, onCancelWrite, onChanged, modifier,
            )
        }
    }
}
