package com.jonaykb.kbteeth.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.jonaykb.kbteeth.data.Kind
import com.jonaykb.kbteeth.data.ReminderState
import com.jonaykb.kbteeth.data.Store
import com.jonaykb.kbteeth.reminders.Planner
import com.jonaykb.kbteeth.reminders.Reminders

@Composable
fun HomeScreen(version: Int, onOpenSettings: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    @Suppress("UNUSED_EXPRESSION") version
    val p = Kb.colors
    val store = Store(context)
    val now = System.currentTimeMillis()
    val brushes = store.brushes()
    val stats = Stats(brushes)
    val todays = stats.byDay[today()].orEmpty()
    val morningDone = todays.firstOrNull { isMorning(it) }
    val nightDone = todays.firstOrNull { !isMorning(it) }
    val wake = Planner.nextWake(context, store)
    val bedtime = Planner.bedtimeFor(store, wake.time)
    val morning = store.load(Kind.MORNING)
    val night = store.load(Kind.NIGHT)
    val missing = missingSetup(context, store)
    val cooldown = Reminders.cooldownUntil(store, now)

    val marks = buildList {
        todays.forEach { add(DialMark(it, p.accent, filled = true)) }
        listOf(morning to p.accent, night to p.night).forEach { (s, color) ->
            if (s.at != 0L && s.at - now < 24 * 3_600_000L) add(DialMark(s.at, color, filled = false))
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
                        Text("Falta configurar", style = MaterialTheme.typography.titleMedium, color = p.ink)
                        Text(missing.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = p.muted)
                    }
                    Icon(Glyphs.Arrow, null, tint = p.warn)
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
                        append(todays.size.toString())
                        withStyle(SpanStyle(color = p.muted)) { append("/2") }
                    },
                    style = MaterialTheme.typography.displayLarge,
                    color = p.ink,
                )
                Eyebrow("lavados hoy")
                Spacer(Modifier.height(6.dp))
                val streak = stats.streak()
                if (streak > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Glyphs.Flame, null, tint = p.warn, modifier = Modifier.padding(end = 4.dp))
                        Text("$streak días seguidos", style = MaterialTheme.typography.labelMedium, color = p.ink)
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SlotCard("Mañana", Glyphs.Sun, p.accent, morningDone, morning, Modifier.weight(1f))
            SlotCard("Noche", Glyphs.Moon, p.night, nightDone, night, Modifier.weight(1f))
        }

        Panel {
            InfoRow(Glyphs.Alarm, if (wake.fromAlarm) "Alarma" else "Despertar (sin alarma)", shortWhen(wake.time))
            Hairline()
            InfoRow(Glyphs.Bed, "A dormir", shortWhen(bedtime))
            if (cooldown != null) {
                Hairline()
                InfoRow(Glyphs.Hourglass, "Etiqueta disponible", shortWhen(cooldown))
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(Glyphs.Tag, null, tint = p.muted)
            Spacer(Modifier.width(10.dp))
            Text(
                "Acerca el móvil a la etiqueta del baño para registrar",
                style = MaterialTheme.typography.bodySmall,
                color = p.muted,
            )
        }
        Spacer(Modifier.height(12.dp))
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
) {
    val p = Kb.colors
    val nagging = done == null && reminder.at != 0L && reminder.nags > 0
    val bg = when {
        done != null -> tint.copy(alpha = if (p.isDark) 0.18f else 0.13f)
        nagging -> p.warn.copy(alpha = 0.12f)
        else -> p.surface
    }
    Panel(modifier, color = bg, padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlyphBadge(if (done != null) Glyphs.Check else glyph, if (nagging) p.warn else tint, size = 38.dp)
            Spacer(Modifier.weight(1f))
            Eyebrow(title)
        }
        Column {
            Text(
                when {
                    done != null -> formatTime(done)
                    reminder.at != 0L -> shortWhen(reminder.at)
                    else -> "—"
                },
                style = MaterialTheme.typography.headlineSmall,
                color = p.ink,
            )
            Text(
                when {
                    done != null -> "Hecho"
                    nagging -> "Pendiente · ${reminder.nags} avisos"
                    reminder.at != 0L -> "Próximo aviso"
                    else -> "Sin aviso"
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
