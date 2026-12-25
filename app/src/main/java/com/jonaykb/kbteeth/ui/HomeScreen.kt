package com.jonaykb.kbteeth.ui

import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.str
import com.jonaykb.kbteeth.plural

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.jonaykb.kbteeth.data.Method
import com.jonaykb.kbteeth.data.ReminderState
import com.jonaykb.kbteeth.data.Store
import com.jonaykb.kbteeth.reminders.BrushChange
import com.jonaykb.kbteeth.reminders.Planner
import com.jonaykb.kbteeth.reminders.Reminders

@Composable
fun HomeScreen(
    version: Int,
    onOpenSettings: () -> Unit,
    onChanged: () -> Unit = {},
    onScanQr: () -> Unit = {},
    onBrushNow: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    @Suppress("UNUSED_EXPRESSION") version
    val p = Kb.colors
    val store = Store(context)
    val now = System.currentTimeMillis()
    val brushes = store.brushes()
    val goal = store.dailyGoal
    val active = store.activeKinds()
    val stats = Stats.of(store)
    val todays = stats.byDay[today()].orEmpty()
    val done = active.associateWith { k -> todays.firstOrNull { slotOf(it, goal) == k } }
    val wake = Planner.nextWake(context, store)
    val bedtime = Planner.bedtimeFor(store, wake.time)
    val missing = missingSetup(context, store)
    val cooldown = Reminders.cooldownUntil(store, now)
    var jokerInfo by remember { mutableStateOf(false) }
    if (jokerInfo) JokerDialog(stats) { jokerInfo = false }

    val marks = buildList {
        todays.forEach { add(DialMark(it, p.colorOf(slotOf(it, goal)), filled = true)) }
        active.forEach { k ->
            val s = store.load(k)
            if (s.at != 0L && s.at - now < 24 * 3_600_000L) add(DialMark(s.at, p.colorOf(k), filled = false))
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Column {
            Eyebrow(longDate(java.time.LocalDate.now()))
            Text(greeting(), style = MaterialTheme.typography.headlineLarge, color = p.ink)
        }

        AnimatedVisibility(missing.isNotEmpty()) {
            Panel(color = p.warn.copy(alpha = 0.12f), onClick = onOpenSettings) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    GlyphBadge(Glyphs.Warn, p.warn)
                    Column(Modifier.weight(1f)) {
                        Text(str(R.string.home_missing), style = MaterialTheme.typography.titleMedium, color = p.ink)
                        Text(missing.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = p.muted)
                    }
                    Icon(Glyphs.Arrow, null, tint = p.warn)
                }
            }
        }

        val update = com.jonaykb.kbteeth.update.Updater.state
        AnimatedVisibility(update.worthShowing()) { UpdateBanner(update) }

        AnimatedVisibility(BrushChange.isDue(store, now)) {
            Panel(color = p.noon.copy(alpha = 0.14f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    GlyphBadge(Glyphs.Tooth, p.noon)
                    Column(Modifier.weight(1f)) {
                        Text(str(R.string.home_brush_due), style = MaterialTheme.typography.titleMedium, color = p.ink)
                        Text(
                            plural(R.plurals.home_brush_age, BrushChange.ageDays(store, now)),
                            style = MaterialTheme.typography.bodySmall, color = p.muted,
                        )
                    }
                }
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    KbButton(str(R.string.home_brush_changed), { BrushChange.markChanged(context); onChanged() }, glyph = Glyphs.Check)
                    GhostButton(str(R.string.home_snooze), { BrushChange.snooze(context); onChanged() })
                }
            }
        }

        DayDial(
            now = now,
            sleepFrom = bedtime,
            sleepTo = wake.time,
            marks = marks,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    buildAnnotatedString {
                        append(countUp(todays.size).toString())
                        withStyle(SpanStyle(color = p.muted)) { append("/$goal") }
                    },
                    style = MaterialTheme.typography.displayLarge,
                    color = p.ink,
                )
                Eyebrow(str(R.string.home_brushes_today))
                Spacer(Modifier.height(6.dp))
                val streak = stats.streak()
                if (streak > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Glyphs.Flame, null, tint = p.warn, modifier = Modifier.padding(end = 4.dp))
                        Text(plural(R.plurals.home_streak, countUp(streak)), style = MaterialTheme.typography.labelMedium, color = p.ink)
                    }
                }
                if (stats.jokers && (streak > 0 || stats.jokersUsed().isNotEmpty())) {
                    Text(
                        jokerStatus(stats),
                        Modifier.clip(CircleShape)
                            .clickable(onClickLabel = str(R.string.joker_how)) { jokerInfo = true }
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = p.muted,
                    )
                }
            }
        }

        when (store.method) {
            Method.QR -> KbButton(
                str(R.string.home_scan_qr), onScanQr, Modifier.fillMaxWidth(),
                color = p.accent, contentColor = p.onAccent, glyph = Glyphs.Qr,
            )
            // Con temporizador el botón empieza el lavado; sin él, lo registra directamente.
            Method.BUTTON -> KbButton(
                if (store.timerEnabled) str(R.string.home_start) else str(R.string.home_done_button),
                onBrushNow, Modifier.fillMaxWidth(),
                color = p.accent, contentColor = p.onAccent,
                glyph = if (store.timerEnabled) Glyphs.Hourglass else Glyphs.Check,
            )
            Method.NFC -> Unit
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            active.forEach { k ->
                SlotCard(
                    k.label, Glyphs.of(k), p.colorOf(k), done[k], store.load(k), Modifier.weight(1f),
                    compact = active.size > 2,
                )
            }
        }

        Panel {
            InfoRow(Glyphs.Alarm, if (wake.fromAlarm) str(R.string.home_alarm) else str(R.string.home_wake), shortWhen(wake.time))
            Hairline()
            InfoRow(Glyphs.Bed, str(R.string.home_bed), shortWhen(bedtime))
            Hairline()
            InfoRow(Glyphs.Sliders, str(R.string.routine_mode), store.mode.label)
            if (cooldown != null) {
                Hairline()
                InfoRow(Glyphs.Hourglass, str(R.string.home_can_record), shortWhen(cooldown))
            }
        }

        when (store.method) {
            Method.NFC -> Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(Glyphs.Tag, null, tint = p.muted)
                Spacer(Modifier.width(10.dp))
                Text(
                    str(R.string.home_nfc_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = p.muted,
                )
            }
            // Los botones de QR y de solo botón van bajo la esfera, a mano nada más abrir la app.
            Method.QR, Method.BUTTON -> Unit
        }
        BottomBarSpace()
    }
}

@Composable
private fun SlotCard(
    title: String,
    glyph: ImageVector,
    tint: Color,
    done: Long?,
    reminder: ReminderState,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val p = Kb.colors
    val nagging = done == null && reminder.at != 0L && reminder.nags > 0
    val bg = when {
        done != null -> tint.copy(alpha = if (p.isDark) 0.18f else 0.13f)
        nagging -> p.warn.copy(alpha = 0.12f)
        else -> p.surface
    }
    Panel(modifier, color = bg, padding = if (compact) 14.dp else 18.dp) {
        if (compact) {
            GlyphBadge(if (done != null) Glyphs.Check else glyph, if (nagging) p.warn else tint, size = 34.dp)
            Eyebrow(title)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlyphBadge(if (done != null) Glyphs.Check else glyph, if (nagging) p.warn else tint, size = 38.dp)
                Spacer(Modifier.weight(1f))
                Eyebrow(title)
            }
        }
        Column {
            Text(
                when {
                    done != null -> formatTime(done)
                    reminder.at != 0L -> if (compact) formatTime(reminder.at) else shortWhen(reminder.at)
                    else -> "—"
                },
                style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                color = p.ink,
            )
            Text(
                when {
                    done != null -> str(R.string.slot_done)
                    nagging -> if (compact) plural(R.plurals.slot_nags, reminder.nags) else plural(R.plurals.slot_pending, reminder.nags)
                    reminder.at != 0L -> if (compact) str(R.string.slot_reminder) else str(R.string.slot_next)
                    else -> str(R.string.slot_none)
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (nagging) p.warn else p.muted,
            )
        }
    }
}

@Composable
private fun InfoRow(glyph: ImageVector, label: String, value: String) {
    val p = Kb.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(glyph, null, tint = p.muted)
        Spacer(Modifier.width(14.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = p.muted, maxLines = 1)
        Text(value, style = MaterialTheme.typography.titleMedium, color = p.ink, maxLines = 1)
    }
}
