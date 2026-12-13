package com.jonaykb.kbteeth.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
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
) {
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
