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
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.jonaykb.kbteeth.data.Method
import com.jonaykb.kbteeth.data.Mode
import com.jonaykb.kbteeth.data.RinseMoment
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

/** Nombre de la app que puso la alarma, para saber de dónde sale. */
fun appName(context: Context, pkg: String?): String {
    if (pkg == null) return "app del reloj"
    return runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)
}

/** Lo que falta para que la app funcione bien. */
fun missingSetup(context: Context, store: Store): List<String> = buildList {
    if (!hasNotifications(context)) add("Notificaciones")
    if (!Planner.canExact(context)) add("Alarmas exactas")
    when (store.method) {
        Method.NFC -> {
            val nfc = NfcAdapter.getDefaultAdapter(context)
            if (nfc == null) add("Este móvil no tiene NFC: usa el QR") else if (!nfc.isEnabled) add("Activar NFC")
            if (!store.tagWritten) add("Escribir la etiqueta")
        }
        Method.QR -> if (!store.qrSaved) add("Guardar el código QR")
        Method.BUTTON -> Unit
    }
}

@Composable
fun SettingsScreen(
    version: Int,
    write: WriteState,
    onStartWrite: () -> Unit,
    onCancelWrite: () -> Unit,
    onChanged: () -> Unit,
    onThemeChange: (Int) -> Unit,
    onRestartSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    @Suppress("UNUSED_EXPRESSION") version
    val store = Store(context)
    val p = Kb.colors

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Column {
            Eyebrow("Configuración")
            Text("Ajustes", style = MaterialTheme.typography.headlineLarge, color = p.ink)
        }
        MethodSection(store, write, onStartWrite, onCancelWrite, onChanged)
        PermissionsSection(store, onChanged)
        Panel {
            SectionTitle(Glyphs.Contrast, "Apariencia")
            Segmented(listOf("Sistema", "Claro", "Oscuro"), store.themeMode, onThemeChange)
            ToggleRow("Fondo según la hora", "Cálido al amanecer y al atardecer, más oscuro de noche", store.timeTint) {
                store.timeTint = it
                onChanged()
            }
        }
        RoutineSection(store, onChanged)
        if (store.mode == Mode.DYNAMIC) {
            Panel {
                SectionTitle(Glyphs.Sliders, "Lo aprendido")
                DynamicInfo(store, onChanged)
            }
        }
        RemindersSection(store, onChanged)
        Panel {
            SectionTitle(Glyphs.Tooth, "Racha y cepillo")
            HabitsEditor(store, onChanged)
        }
        RinseSection(store, onChanged)
        RegisterSection(store, onChanged)
        BackupSection(onChanged, onThemeChange)
        UpdateSection(com.jonaykb.kbteeth.update.Updater.state)
        if (store.method != Method.BUTTON) EmergencySection(store.method, onChanged)
        GhostButton("Repetir la configuración inicial", onRestartSetup, Modifier.fillMaxWidth())
        Text(
            "KB Teeth",
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            style = MaterialTheme.typography.labelSmall,
            color = p.muted.copy(alpha = 0.6f),
            textAlign = TextAlign.Center,
        )
        BottomBarSpace()
    }
}

@Composable
internal fun SectionTitle(glyph: ImageVector, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(glyph, null, tint = Kb.colors.ink, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = Kb.colors.ink)
    }
}

@SuppressLint("BatteryLife")
@Composable
internal fun PermissionsSection(store: Store, onChanged: () -> Unit, showTitle: Boolean = true) {
    val context = LocalContext.current
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onChanged() }
    val wake = Planner.nextWake(context, store)
    val nfc = NfcAdapter.getDefaultAdapter(context)

    Panel {
        if (showTitle) SectionTitle(Glyphs.Bell, "Permisos")
        PermissionRow(Glyphs.Bell, "Notificaciones", "Para poder avisarte", hasNotifications(context)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                )
            }
        }
        PermissionRow(Glyphs.Timer, "Alarmas exactas", "Avisos a su hora", Planner.canExact(context)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                )
            }
        }
        PermissionRow(
            Glyphs.Alarm, "Tu alarma",
            if (wake.fromAlarm) "Detectada: ${shortWhen(wake.time)} · ${appName(context, wake.source)}"
            else "No hay alarma en las próximas 30 h",
            wake.fromAlarm, action = null,
        ) {}
        if (store.method == Method.NFC) {
            PermissionRow(
                Glyphs.Tag, "NFC",
                when {
                    nfc == null -> "Este móvil no tiene NFC"
                    nfc.isEnabled -> "Activado"
                    else -> "Desactivado"
                },
                nfc?.isEnabled == true, action = if (nfc == null) null else "Activar",
            ) { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }
        }
        PermissionRow(Glyphs.Battery, "Batería sin restricciones", "Evita avisos retrasados", ignoresBattery(context)) {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
            )
        }
    }
}

@Composable
private fun PermissionRow(
    glyph: ImageVector,
    title: String,
    detail: String,
    ok: Boolean,
    action: String? = "Permitir",
    onRequest: () -> Unit,
) {
    val p = Kb.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box {
            GlyphBadge(glyph, if (ok) p.accent else p.warn, size = 40.dp)
            Box(
                Modifier.align(Alignment.BottomEnd).size(16.dp).clip(CircleShape).background(p.surface).padding(2.dp)
                    .clip(CircleShape).background(if (ok) p.accent else p.warn),
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (ok) Glyphs.Check else Glyphs.Cross, null, tint = p.surface, modifier = Modifier.size(9.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = p.ink)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
        if (!ok && action != null) {
            Text(
                action,
                Modifier.clip(CircleShape).background(p.ink).clickable(onClick = onRequest)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = p.bg,
            )
        }
    }
}

@Composable
internal fun TagSection(
    store: Store,
    write: WriteState,
    onStartWrite: () -> Unit,
    onCancelWrite: () -> Unit,
    onChanged: () -> Unit,
) {
    val p = Kb.colors
    Panel(color = if (store.tagWritten) p.surface else p.ink) {
        val fg = if (store.tagWritten) p.ink else p.bg
        val sub = if (store.tagWritten) p.muted else p.bg.copy(alpha = 0.7f)
        Row(verticalAlignment = Alignment.CenterVertically) {
            TagPulse(active = write.writing, tint = if (store.tagWritten) p.accent else p.bg)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Eyebrow("Etiqueta del baño", color = sub)
                Text(
                    when {
                        write.writing -> "Acerca la etiqueta"
                        store.tagWritten -> "Configurada"
                        else -> "Sin configurar"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    color = fg,
                )
            }
        }
        Text(
            when {
                write.writing -> "Pon la etiqueta en la parte de atrás del móvil y no la muevas hasta que acabe."
                store.tagWritten -> "Solo cuentan los lavados registrados con tu etiqueta. Puedes escribir más como repuesto."
                else -> "Usa una pegatina NFC (NTAG213 o NTAG215). Escríbela aquí y pégala junto al lavabo."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = sub,
        )
        write.message?.let {
            Text(it, style = MaterialTheme.typography.labelLarge, color = if (write.ok) p.accent else p.warn)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (write.writing) {
                GhostButton("Cancelar", onCancelWrite, color = fg)
            } else {
                KbButton(
                    if (store.tagWritten) "Escribir otra" else "Escribir etiqueta",
                    onStartWrite,
                    color = if (store.tagWritten) p.ink else p.accent,
                    contentColor = if (store.tagWritten) p.bg else p.onAccent,
                    glyph = Glyphs.Tag,
                )
                if (store.tagWritten) {
                    GhostButton("Invalidar", {
                        store.tagToken = null
                        store.tagWritten = false
                        onChanged()
                    })
                }
            }
        }
    }
}

/** Glifo de etiqueta con ondas que se expanden mientras se espera la etiqueta. */
@Composable
private fun TagPulse(active: Boolean, tint: androidx.compose.ui.graphics.Color) {
    val t = rememberInfiniteTransition(label = "pulse")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
        if (active) {
            Canvas(Modifier.fillMaxSize()) {
                for (i in 0 until 2) {
                    val f = (phase + i * 0.5f) % 1f
                    drawCircle(tint.copy(alpha = (1f - f) * 0.6f), size.minDimension / 2f * (0.45f + 0.55f * f), style = Stroke(4f))
                }
            }
        }
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Glyphs.Tag, null, tint = tint, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun RegisterSection(store: Store, onChanged: () -> Unit) {
    fun set(block: () -> Unit) { block(); onChanged() }
    Panel {
        SectionTitle(Glyphs.Hourglass, "Registro")
        Stepper(
            "Espera entre registros", store.cooldownMin, ::durationLabel, 30, 30, 8 * 60,
            detail = "Evita registrar dos veces seguidas",
        ) { set { store.cooldownMin = it } }
        Hairline()
        ToggleRow(
            "Temporizador de 2 minutos",
            "Al escanear empieza la cuenta atrás; el lavado cuenta al terminarla",
            store.timerEnabled,
        ) { set { store.timerEnabled = it } }
        Hairline()
        ToggleRow("Sonido al registrar", "Además de la vibración", store.feedbackSound) {
            set { store.feedbackSound = it }
        }
    }
}

@Composable
private fun RinseSection(store: Store, onChanged: () -> Unit) {
    val p = Kb.colors
    fun set(block: () -> Unit) { block(); onChanged() }
    Panel {
        SectionTitle(Glyphs.Drop, "Enjuague bucal")
        ToggleRow(
            "Usar enjuague",
            "Cuenta atrás para enjuagarte después de lavarte los dientes",
            store.rinseEnabled,
        ) { set { store.rinseEnabled = it } }
        if (store.rinseEnabled) {
            Eyebrow("Cuándo")
            Segmented(RinseMoment.entries.map { it.label }, store.rinseMoment.ordinal, {
                set { store.rinseMoment = RinseMoment.entries[it] }
            })
            Text(
                when (store.rinseMoment) {
                    RinseMoment.AFTER -> "Al acabar el temporizador del cepillado empieza el del enjuague."
                    RinseMoment.LATER ->
                        "Te aviso un rato después. Es lo que recomiendan los dentistas: enjuagarte justo " +
                            "después se lleva el flúor que deja la pasta."
                },
                style = MaterialTheme.typography.bodySmall, color = p.muted,
            )
            if (store.rinseMoment == RinseMoment.LATER) {
                Stepper(
                    "Avisarme tras", store.rinseDelayMin, ::durationLabel, 15, 15, 180,
                    detail = "Tiempo desde el lavado",
                ) { set { store.rinseDelayMin = it } }
            }
            Hairline()
            Eyebrow("Después de")
            Segmented(listOf("El de la noche", "Todos"), if (store.rinseNightOnly) 0 else 1, {
                set { store.rinseNightOnly = it == 0 }
            })
            Stepper(
                "Duración", store.rinseSeconds, { "$it s" }, 15, 15, 90,
                detail = "Mira la etiqueta: la mayoría pide 30 o 60 s",
            ) { set { store.rinseSeconds = it } }
        }
    }
}

@Composable
private fun RemindersSection(store: Store, onChanged: () -> Unit) {
    fun set(block: () -> Unit) { block(); onChanged() }
    Panel {
        SectionTitle(Glyphs.Bell, "Avisos")
        NagsEditor(store, onChanged, withCooldown = false)
        Hairline()
        Stepper(
            "Corregir alarma", store.alarmFixMin, { if (it == 0) "No" else "+${durationLabel(it)}" }, 15, 0, 120,
            detail = if (com.jonaykb.kbteeth.data.isXiaomi()) "Tu Xiaomi da la alarma 1 h antes de la real"
            else "Si la alarma detectada sale antes de la real",
        ) { set { store.alarmFixMin = it } }
        Hairline()
        ToggleRow("Resumen semanal", "Los lunes, cómo te fue la semana anterior", store.weeklyEnabled) {
            set { store.weeklyEnabled = it }
        }
    }
}

@Composable
private fun RoutineSection(store: Store, onChanged: () -> Unit) {
    val p = Kb.colors
    Panel {
        SectionTitle(Glyphs.Dial, "Rutina")
        Eyebrow("Veces al día")
        Segmented(listOf("1", "2", "3"), store.dailyGoal - 1, { store.dailyGoal = it + 1; onChanged() })
        Eyebrow("Modo")
        Segmented(listOf("Fijas", "Alarma", "Dinámico"), store.mode.ordinal, {
            store.mode = Mode.entries[it]
            onChanged()
        })
        Text(MODE_TEXTS.getValue(store.mode), style = MaterialTheme.typography.bodySmall, color = p.muted)
        Hairline()
        TimesEditor(store, onChanged)
    }
}

@Composable
private fun EmergencySection(method: Method, onChanged: () -> Unit) {
    val context = LocalContext.current
    val p = Kb.colors
    var open by remember { mutableStateOf(false) }
    var phrase by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }

    Panel {
        SectionTitle(Glyphs.Warn, "Emergencia")
        if (!open) {
            val what = if (method == Method.QR) "el código" else "la etiqueta"
            Text("Solo si has perdido $what.", style = MaterialTheme.typography.bodyMedium, color = p.muted)
            GhostButton("Registrar sin $what", { open = true })
        } else {
            Text(
                "Escribe \"$EMERGENCY_PHRASE\" para registrar un lavado a mano.",
                style = MaterialTheme.typography.bodyMedium, color = p.muted,
            )
            OutlinedTextField(
                phrase, { phrase = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = p.ink, unfocusedBorderColor = p.line,
                    focusedTextColor = p.ink, unfocusedTextColor = p.ink, cursorColor = p.accent,
                ),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KbButton(
                    "Registrar",
                    enabled = phrase.trim() == EMERGENCY_PHRASE,
                    onClick = {
                        result = when (val r = Reminders.recordBrush(context, method = "button")) {
                            is Reminders.Result.Recorded -> "Registrado a las ${formatTime(r.time)}."
                            is Reminders.Result.Cooldown -> "Espera: vuelve a contar a partir de ${fromLabel(r.until)}."
                        }
                        phrase = ""
                        open = false
                        onChanged()
                    },
                )
                GhostButton("Cancelar", { open = false; phrase = "" })
            }
        }
        result?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = p.ink) }
    }
}
