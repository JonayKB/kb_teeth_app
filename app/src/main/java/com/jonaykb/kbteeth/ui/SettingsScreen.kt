package com.jonaykb.kbteeth.ui

import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.str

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
import androidx.compose.foundation.layout.FlowRow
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

private val EMERGENCY_PHRASE get() = str(R.string.emergency_phrase)

fun hasNotifications(context: Context) =
    NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED)

fun ignoresBattery(context: Context) =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

/** Nombre de la app que puso la alarma, para saber de dónde sale. */
fun appName(context: Context, pkg: String?): String {
    if (pkg == null) return str(R.string.clock_app_fallback)
    return runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)
}

/** Lo que falta para que la app funcione bien. */
fun missingSetup(context: Context, store: Store): List<String> = buildList {
    if (!hasNotifications(context)) add(str(R.string.perm_notifications))
    if (!Planner.canExact(context)) add(str(R.string.perm_exact))
    when (store.method) {
        Method.NFC -> {
            val nfc = NfcAdapter.getDefaultAdapter(context)
            if (nfc == null) add(str(R.string.todo_no_nfc)) else if (!nfc.isEnabled) add(str(R.string.todo_enable_nfc))
            if (!store.tagWritten) add(str(R.string.todo_write_tag))
        }
        Method.QR -> if (!store.qrSaved) add(str(R.string.todo_save_qr))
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
            Eyebrow(str(R.string.settings_eyebrow))
            Text(str(R.string.settings_title), style = MaterialTheme.typography.headlineLarge, color = p.ink)
        }
        MethodSection(store, write, onStartWrite, onCancelWrite, onChanged)
        PermissionsSection(store, onChanged)
        Panel {
            SectionTitle(Glyphs.Contrast, str(R.string.settings_appearance))
            Segmented(listOf(str(R.string.theme_system), str(R.string.theme_light), str(R.string.theme_dark)), store.themeMode, onThemeChange)
            ToggleRow(str(R.string.settings_time_tint), str(R.string.settings_time_tint_text), store.timeTint) {
                store.timeTint = it
                onChanged()
            }
        }
        RoutineSection(store, onChanged)
        if (store.mode == Mode.DYNAMIC) {
            Panel {
                SectionTitle(Glyphs.Sliders, str(R.string.settings_learned))
                DynamicInfo(store, onChanged)
            }
        }
        RemindersSection(store, onChanged)
        Panel {
            SectionTitle(Glyphs.Tooth, str(R.string.settings_streak_brush))
            HabitsEditor(store, onChanged)
        }
        RinseSection(store, onChanged)
        RegisterSection(store, onChanged)
        BackupSection(onChanged, onThemeChange)
        UpdateSection(com.jonaykb.kbteeth.update.Updater.state)
        if (store.method != Method.BUTTON) EmergencySection(store.method, onChanged)
        GhostButton(str(R.string.settings_restart_setup), onRestartSetup, Modifier.fillMaxWidth())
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
        if (showTitle) SectionTitle(Glyphs.Bell, str(R.string.settings_permissions))
        PermissionRow(Glyphs.Bell, str(R.string.perm_notifications), str(R.string.perm_notifications_text), hasNotifications(context)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                )
            }
        }
        PermissionRow(Glyphs.Timer, str(R.string.perm_exact), str(R.string.perm_exact_text), Planner.canExact(context)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                )
            }
        }
        PermissionRow(
            Glyphs.Alarm, str(R.string.perm_alarm),
            if (wake.fromAlarm) str(R.string.perm_alarm_found, shortWhen(wake.time), appName(context, wake.source))
            else str(R.string.perm_alarm_none),
            wake.fromAlarm, action = null,
        ) {}
        if (store.method == Method.NFC) {
            PermissionRow(
                Glyphs.Tag, "NFC",
                when {
                    nfc == null -> str(R.string.perm_no_nfc)
                    nfc.isEnabled -> str(R.string.perm_nfc_on)
                    else -> str(R.string.perm_nfc_off)
                },
                nfc?.isEnabled == true, action = if (nfc == null) null else str(R.string.perm_enable),
            ) { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }
        }
        PermissionRow(Glyphs.Battery, str(R.string.perm_battery), str(R.string.perm_battery_text), ignoresBattery(context)) {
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
    action: String? = str(R.string.perm_allow),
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
                Eyebrow(str(R.string.tag_title), color = sub)
                Text(
                    when {
                        write.writing -> str(R.string.tag_writing)
                        store.tagWritten -> str(R.string.tag_ready)
                        else -> str(R.string.tag_missing)
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    color = fg,
                )
            }
        }
        Text(
            when {
                write.writing -> str(R.string.tag_writing_text)
                store.tagWritten -> str(R.string.tag_ready_text)
                else -> str(R.string.tag_missing_text)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = sub,
        )
        write.message?.let {
            Text(it, style = MaterialTheme.typography.labelLarge, color = if (write.ok) p.accent else p.warn)
        }
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (write.writing) {
                GhostButton(str(R.string.common_cancel), onCancelWrite, color = fg)
            } else {
                KbButton(
                    if (store.tagWritten) str(R.string.tag_write_another) else str(R.string.tag_write),
                    onStartWrite,
                    color = if (store.tagWritten) p.ink else p.accent,
                    contentColor = if (store.tagWritten) p.bg else p.onAccent,
                    glyph = Glyphs.Tag,
                )
                if (store.tagWritten) {
                    GhostButton(str(R.string.tag_invalidate), {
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
        SectionTitle(Glyphs.Hourglass, str(R.string.settings_logging))
        Stepper(
            str(R.string.cooldown), store.cooldownMin, ::durationLabel, 30, 30, 8 * 60,
            detail = str(R.string.cooldown_text),
        ) { set { store.cooldownMin = it } }
        Hairline()
        ToggleRow(
            str(R.string.timer_setting),
            str(R.string.timer_setting_text),
            store.timerEnabled,
        ) { set { store.timerEnabled = it } }
        Hairline()
        ToggleRow(str(R.string.sound_setting), str(R.string.sound_setting_text), store.feedbackSound) {
            set { store.feedbackSound = it }
        }
    }
}

@Composable
private fun RinseSection(store: Store, onChanged: () -> Unit) {
    val p = Kb.colors
    fun set(block: () -> Unit) { block(); onChanged() }
    Panel {
        SectionTitle(Glyphs.Drop, str(R.string.rinse_title))
        ToggleRow(
            str(R.string.rinse_use),
            str(R.string.rinse_use_text),
            store.rinseEnabled,
        ) { set { store.rinseEnabled = it } }
        if (store.rinseEnabled) {
            Eyebrow(str(R.string.rinse_when))
            Segmented(RinseMoment.entries.map { it.label }, store.rinseMoment.ordinal, {
                set { store.rinseMoment = RinseMoment.entries[it] }
            })
            Text(
                when (store.rinseMoment) {
                    RinseMoment.AFTER -> str(R.string.rinse_after_text)
                    RinseMoment.LATER ->
                        str(R.string.rinse_later_text)
                },
                style = MaterialTheme.typography.bodySmall, color = p.muted,
            )
            if (store.rinseMoment == RinseMoment.LATER) {
                Stepper(
                    str(R.string.rinse_delay), store.rinseDelayMin, ::durationLabel, 15, 15, 180,
                    detail = str(R.string.rinse_delay_text),
                ) { set { store.rinseDelayMin = it } }
            }
            Hairline()
            Eyebrow(str(R.string.rinse_after_which))
            Segmented(listOf(str(R.string.rinse_night_only), str(R.string.rinse_all)), if (store.rinseNightOnly) 0 else 1, {
                set { store.rinseNightOnly = it == 0 }
            })
            Stepper(
                str(R.string.rinse_duration), store.rinseSeconds, { str(R.string.fmt_seconds, it) }, 15, 15, 90,
                detail = str(R.string.rinse_duration_text),
            ) { set { store.rinseSeconds = it } }
        }
    }
}

@Composable
private fun RemindersSection(store: Store, onChanged: () -> Unit) {
    fun set(block: () -> Unit) { block(); onChanged() }
    Panel {
        SectionTitle(Glyphs.Bell, str(R.string.settings_reminders))
        NagsEditor(store, onChanged, withCooldown = false)
        Hairline()
        Stepper(
            str(R.string.alarm_fix), store.alarmFixMin, { if (it == 0) str(R.string.common_no) else "+${durationLabel(it)}" }, 15, 0, 120,
            detail = if (com.jonaykb.kbteeth.data.isXiaomi()) str(R.string.alarm_fix_xiaomi)
            else str(R.string.alarm_fix_text),
        ) { set { store.alarmFixMin = it } }
        Hairline()
        ToggleRow(str(R.string.weekly), str(R.string.weekly_text), store.weeklyEnabled) {
            set { store.weeklyEnabled = it }
        }
    }
}

@Composable
private fun RoutineSection(store: Store, onChanged: () -> Unit) {
    val p = Kb.colors
    Panel {
        SectionTitle(Glyphs.Dial, str(R.string.settings_routine))
        Eyebrow(str(R.string.routine_times))
        Segmented(listOf("1", "2", "3"), store.dailyGoal - 1, { store.dailyGoal = it + 1; onChanged() })
        Eyebrow(str(R.string.routine_mode))
        Segmented(listOf(str(R.string.mode_short_fixed), str(R.string.mode_short_alarm), str(R.string.mode_dynamic)), store.mode.ordinal, {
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
        SectionTitle(Glyphs.Warn, str(R.string.emergency))
        if (!open) {
            val what = if (method == Method.QR) str(R.string.emergency_the_code) else str(R.string.emergency_the_tag)
            Text(str(R.string.emergency_lost, what), style = MaterialTheme.typography.bodyMedium, color = p.muted)
            GhostButton(str(R.string.emergency_button, what), { open = true })
        } else {
            Text(
                str(R.string.emergency_type, EMERGENCY_PHRASE),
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
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                KbButton(
                    str(R.string.emergency_record),
                    enabled = phrase.trim() == EMERGENCY_PHRASE,
                    onClick = {
                        result = when (val r = Reminders.recordBrush(context, method = "button")) {
                            is Reminders.Result.Recorded -> str(R.string.recorded_at, formatTime(r.time))
                            is Reminders.Result.Cooldown -> str(R.string.cooldown_until, fromLabel(r.until))
                        }
                        phrase = ""
                        open = false
                        onChanged()
                    },
                )
                GhostButton(str(R.string.common_cancel), { open = false; phrase = "" })
            }
        }
        result?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = p.ink) }
    }
}
