package com.jonaykb.kbteeth.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import com.jonaykb.kbteeth.data.Store
import com.jonaykb.kbteeth.reminders.Planner
import com.jonaykb.kbteeth.reminders.Reminders

private const val EMERGENCY_PHRASE = "LO PROMETO"

fun hasNotifications(context: Context) =
    NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED)

fun ignoresBattery(context: Context) =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

/** Lo que falta para que la app funcione bien. */
fun missingSetup(context: Context, store: Store): List<String> = buildList {
    if (!hasNotifications(context)) add("Permiso de notificaciones")
    if (!Planner.canExact(context)) add("Permiso de alarmas y recordatorios")
    val nfc = NfcAdapter.getDefaultAdapter(context)
    if (nfc == null) add("Este móvil no tiene NFC") else if (!nfc.isEnabled) add("Activar NFC")
    if (!store.tagWritten) add("Escribir la etiqueta NFC del baño")
}

@Composable
fun SettingsScreen(
    version: Int,
    writing: Boolean,
    writeMessage: String?,
    onStartWrite: () -> Unit,
    onCancelWrite: () -> Unit,
    onChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    @Suppress("UNUSED_EXPRESSION") version
    val store = Store(context)

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Ajustes", style = MaterialTheme.typography.headlineMedium)
        PermissionsSection(store, onChanged)
        TagSection(store, writing, writeMessage, onStartWrite, onCancelWrite, onChanged)
        RemindersSection(store, onChanged)
        EmergencySection(onChanged)
    }
}

@SuppressLint("BatteryLife")
@Composable
private fun PermissionsSection(store: Store, onChanged: () -> Unit) {
    val context = LocalContext.current
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onChanged() }
    val wake = Planner.nextWake(context, store)
    val nfc = NfcAdapter.getDefaultAdapter(context)

    SectionCard("Permisos") {
        PermissionRow(
            "Notificaciones", "Para poder avisarte.", hasNotifications(context),
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                )
            }
        }
        PermissionRow(
            "Alarmas y recordatorios", "Para avisarte a la hora exacta.", Planner.canExact(context),
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                )
            }
        }
        PermissionRow(
            "Leer tu alarma",
            if (wake.fromAlarm) "Detectada: ${whenLabel(wake.time)}."
            else "No veo ninguna alarma en las próximas 30 h. Ponla en tu app de Reloj.",
            wake.fromAlarm,
            buttonText = null,
        ) {}
        PermissionRow(
            "NFC",
            when {
                nfc == null -> "Este móvil no tiene NFC."
                nfc.isEnabled -> "Activado."
                else -> "Está desactivado."
            },
            nfc?.isEnabled == true,
            buttonText = if (nfc == null) null else "Activar",
        ) { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }
        PermissionRow(
            "Sin restricción de batería",
            "Recomendado: evita que Android retrase los avisos.",
            ignoresBattery(context),
        ) {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
            )
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    detail: String,
    ok: Boolean,
    buttonText: String? = "Dar permiso",
    onRequest: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${if (ok) "✅" else "⚠️"} $title", style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        if (!ok && buttonText != null) {
            Button(onClick = onRequest) { Text(buttonText) }
        }
    }
}

@Composable
private fun TagSection(
    store: Store,
    writing: Boolean,
    writeMessage: String?,
    onStartWrite: () -> Unit,
    onCancelWrite: () -> Unit,
    onChanged: () -> Unit,
) {
    SectionCard("Etiqueta NFC del baño") {
        Text(
            if (store.tagWritten) "✅ Tienes una etiqueta configurada. Puedes escribir más como repuesto."
            else "Escribe una etiqueta NFC (NTAG213/215) y pégala junto al lavabo o el cepillo. " +
                "Solo contarán los lavados registrados con ella."
        )
        if (writing) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator()
                Text("Acerca la etiqueta a la parte trasera del móvil…", Modifier.weight(1f))
            }
            OutlinedButton(onClick = onCancelWrite) { Text("Cancelar") }
        } else {
            Button(onClick = onStartWrite) { Text("Escribir etiqueta") }
        }
        if (writeMessage != null) Text(writeMessage)
        if (store.tagWritten && !writing) {
            OutlinedButton(onClick = {
                store.tagToken = null
                store.tagWritten = false
                onChanged()
            }) { Text("Invalidar etiquetas anteriores") }
        }
    }
}

@Composable
private fun RemindersSection(store: Store, onChanged: () -> Unit) {
    fun set(block: () -> Unit) { block(); onChanged() }
    SectionCard("Avisos") {
        Stepper("Aviso después de la alarma", store.morningDelayMin, { "$it min" }, 5, 0, 120) {
            set { store.morningDelayMin = it }
        }
        Stepper("Horas de sueño", store.sleepMinutes, { minutesLabel(it) }, 15, 5 * 60, 11 * 60) {
            set { store.sleepMinutes = it }
        }
        Stepper("Aviso antes de dormir", store.nightLeadMin, { "$it min" }, 5, 0, 120) {
            set { store.nightLeadMin = it }
        }
        Stepper("Repetir cada", store.nagIntervalMin, { "$it min" }, 5, 5, 60) {
            set { store.nagIntervalMin = it }
        }
        Stepper("Máximo de avisos", store.maxNags, { "$it" }, 1, 1, 20) {
            set { store.maxNags = it }
        }
        Stepper("Despertar si no hay alarma", store.fallbackWakeMin, { minutesLabel(it) }, 15, 0, 24 * 60 - 15) {
            set { store.fallbackWakeMin = it }
        }
    }
}

@Composable
private fun EmergencySection(onChanged: () -> Unit) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var phrase by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }

    SectionCard("Emergencia") {
        if (!open) {
            OutlinedButton(onClick = { open = true }) { Text("No tengo la etiqueta…") }
        } else {
            Text("Solo si has perdido la etiqueta. Escribe \"$EMERGENCY_PHRASE\" para registrar un lavado a mano.")
            OutlinedTextField(phrase, { phrase = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(
                enabled = phrase.trim() == EMERGENCY_PHRASE,
                onClick = {
                    result = if (Reminders.recordBrush(context)) "Registrado." else "Ya había uno hace un momento."
                    phrase = ""
                    open = false
                    onChanged()
                },
            ) { Text("Registrar lavado") }
        }
        result?.let { Text(it) }
    }
}
