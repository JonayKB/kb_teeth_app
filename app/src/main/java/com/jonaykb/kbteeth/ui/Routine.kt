package com.jonaykb.kbteeth.ui

import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.str
import com.jonaykb.kbteeth.plural

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jonaykb.kbteeth.data.Kind
import com.jonaykb.kbteeth.data.Mode
import com.jonaykb.kbteeth.data.Store
import com.jonaykb.kbteeth.data.kindsFor
import com.jonaykb.kbteeth.reminders.Learner
import com.jonaykb.kbteeth.reminders.Planner

/** Textos de cada opción de "veces al día". */
val GOAL_OPTIONS get() = listOf(
    Triple(1, str(R.string.goal_1), str(R.string.goal_1_text)),
    Triple(2, str(R.string.goal_2), str(R.string.goal_2_text)),
    Triple(3, str(R.string.goal_3), str(R.string.goal_3_text)),
)

val MODE_TEXTS get() = mapOf(
    Mode.FIXED to str(R.string.mode_fixed_text),
    Mode.ALARM to str(R.string.mode_alarm_text),
    Mode.DYNAMIC to str(R.string.mode_dynamic_text),
)

fun modeGlyph(mode: Mode): ImageVector = when (mode) {
    Mode.FIXED -> Glyphs.Dial
    Mode.ALARM -> Glyphs.Alarm
    Mode.DYNAMIC -> Glyphs.Sliders
}

/** Opción grande que se marca al tocarla. */
@Composable
fun ChoiceCard(
    title: String,
    detail: String,
    selected: Boolean,
    glyphs: List<Pair<ImageVector, androidx.compose.ui.graphics.Color>>,
    badge: String? = null,
    onClick: () -> Unit,
) {
    val p = Kb.colors
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(p.surface)
            .border(2.dp, if (selected) p.ink else p.surface, shape)
            .clickable(onClick = onClick).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                glyphs.forEach { (g, c) -> GlyphBadge(g, c, size = 40.dp, background = c.copy(alpha = 0.16f)) }
            }
            Spacer(Modifier.weight(1f))
            badge?.let { Chip(it, color = p.onAccent, background = p.accent) }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(24.dp).clip(CircleShape)
                    .background(if (selected) p.ink else p.surfaceAlt),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Icon(Glyphs.Check, null, tint = p.bg, modifier = Modifier.size(14.dp))
            }
        }
        Text(title, style = MaterialTheme.typography.titleLarge, color = p.ink)
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = p.muted)
    }
}

@Composable
fun GoalChoices(store: Store, onChanged: () -> Unit) {
    val p = Kb.colors
    GOAL_OPTIONS.forEach { (goal, title, detail) ->
        ChoiceCard(
            title, detail, store.dailyGoal == goal,
            kindsFor(goal).map { Glyphs.of(it) to p.colorOf(it) },
            badge = if (goal == 2) str(R.string.recommended) else null,
        ) { store.dailyGoal = goal; onChanged() }
    }
}

@Composable
fun ModeChoices(store: Store, onChanged: () -> Unit) {
    val p = Kb.colors
    Mode.entries.forEach { mode ->
        ChoiceCard(
            mode.label, MODE_TEXTS.getValue(mode), store.mode == mode,
            listOf(modeGlyph(mode) to p.ink),
            badge = if (mode == Mode.DYNAMIC) str(R.string.mode_dynamic_badge) else null,
        ) { store.mode = mode; onChanged() }
    }
}

/** Hora del día con − y +, en pasos de 15 min. La noche llega hasta las 03:45. */
@Composable
private fun TimeStepper(label: String, minute: Int, from: Int, to: Int, detail: String? = null, onChange: (Int) -> Unit) {
    val value = if (from >= 12 * 60 && minute < 4 * 60) minute + 24 * 60 else minute
    Stepper(label, value, { minutesLabel(it % (24 * 60)) }, 15, from, to, detail) { onChange(it % (24 * 60)) }
}

/** Horarios según el modo: horas fijas, o los márgenes respecto a la alarma. */
@Composable
fun TimesEditor(store: Store, onChanged: () -> Unit) {
    val context = LocalContext.current
    val p = Kb.colors
    fun set(block: () -> Unit) { block(); onChanged() }
    val active = store.activeKinds()

    if (store.mode == Mode.FIXED) {
        if (Kind.MORNING in active) {
            TimeStepper(str(R.string.kind_morning), store.fixedMorningMin, 4 * 60, 12 * 60) { set { store.fixedMorningMin = it } }
        }
    } else {
        val wake = Planner.nextWake(context, store)
        Text(
            if (wake.fromAlarm) str(R.string.next_alarm, shortWhen(wake.time)) else str(R.string.no_alarm_30h),
            style = MaterialTheme.typography.bodyMedium, color = if (wake.fromAlarm) p.ink else p.warn,
        )
        if (Kind.MORNING in active) {
            Stepper(str(R.string.after_alarm), store.morningDelayMin, { str(R.string.fmt_minutes, it) }, 5, 0, 120) {
                set { store.morningDelayMin = it }
            }
        }
    }
    if (Kind.MIDDAY in active) {
        TimeStepper(str(R.string.after_lunch), store.fixedMiddayMin, 12 * 60, 16 * 60 + 45, str(R.string.same_time_daily)) {
            set { store.fixedMiddayMin = it }
        }
    }
    if (store.mode == Mode.FIXED) {
        TimeStepper(str(R.string.kind_night), store.fixedNightMin, 18 * 60, 27 * 60 + 45) { set { store.fixedNightMin = it } }
    } else {
        Stepper(str(R.string.sleep_hours), store.sleepMinutes, ::minutesLabel, 15, 5 * 60, 11 * 60) { set { store.sleepMinutes = it } }
        Stepper(str(R.string.before_sleep), store.nightLeadMin, { str(R.string.fmt_minutes, it) }, 5, 0, 120) { set { store.nightLeadMin = it } }
        Stepper(
            str(R.string.fallback_wake), store.fallbackWakeMin, ::minutesLabel, 15, 0, 24 * 60 - 15,
        ) { set { store.fallbackWakeMin = it } }
    }
}

/** Qué ha aprendido el modo dinámico para cada momento. */
@Composable
fun DynamicInfo(store: Store, onChanged: () -> Unit) {
    val p = Kb.colors
    Text(
        str(R.string.dynamic_info),
        style = MaterialTheme.typography.bodySmall, color = p.muted,
    )
    store.activeKinds().forEach { k ->
        val off = store.offset(k)
        val (hits, total) = Learner.hitRate(store, k)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Glyphs.of(k), null, tint = p.colorOf(k), modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(k.label, style = MaterialTheme.typography.bodyLarge, color = p.ink)
                Text(
                    when {
                        off == 0 -> str(R.string.not_moved)
                        off < 0 -> str(R.string.moved_earlier, durationLabel(-off))
                        else -> str(R.string.moved_later, durationLabel(off))
                    },
                    style = MaterialTheme.typography.bodySmall, color = p.muted,
                )
            }
            Text(
                if (total == 0) str(R.string.no_data) else str(R.string.hits, hits, total),
                style = MaterialTheme.typography.titleMedium, color = p.ink,
            )
        }
    }
    GhostButton(str(R.string.learn_reset), {
        Kind.entries.forEach {
            store.setOffset(it, 0)
            store.setOutcomesRaw(it, "")
        }
        onChanged()
    })
}

/** Comodín de la racha y aviso de cambio de cepillo. */
@Composable
fun HabitsEditor(store: Store, onChanged: () -> Unit, showChangedButton: Boolean = true) {
    val context = LocalContext.current
    val p = Kb.colors
    ToggleRow(
        str(R.string.joker),
        str(R.string.joker_text),
        store.jokerEnabled,
    ) { store.jokerEnabled = it; onChanged() }
    Hairline()
    ToggleRow(
        str(R.string.brush_change),
        str(R.string.brush_change_text),
        store.brushChangeEnabled,
    ) { store.brushChangeEnabled = it; onChanged() }
    if (store.brushChangeEnabled) {
        Stepper(str(R.string.brush_every), store.brushChangeDays, { plural(R.plurals.fmt_days, it) }, 15, 30, 180) {
            store.brushChangeDays = it
            onChanged()
        }
        if (store.brushChangedAt == 0L) store.brushChangedAt = System.currentTimeMillis()
        val due = com.jonaykb.kbteeth.reminders.BrushChange.dueAt(store)
        val day = 24 * 60 * 60_000L
        Stepper(
            str(R.string.brush_age), com.jonaykb.kbteeth.reminders.BrushChange.ageDays(store),
            { if (it == 0) str(R.string.brush_new) else plural(R.plurals.fmt_days, it) }, 7, 0, 365,
            detail = due?.let { str(R.string.brush_due, dayLabel(dateOf(it))) },
        ) {
            store.brushChangedAt = System.currentTimeMillis() - it * day
            store.brushSnoozeUntil = 0L
            onChanged()
        }
        if (showChangedButton) {
            GhostButton(str(R.string.brush_changed_today), {
                com.jonaykb.kbteeth.reminders.BrushChange.markChanged(context)
                onChanged()
            })
        }
    }
}

/** Ajustes de insistencia de los avisos. */
@Composable
fun NagsEditor(store: Store, onChanged: () -> Unit, withCooldown: Boolean = true) {
    fun set(block: () -> Unit) { block(); onChanged() }
    Stepper(str(R.string.repeat_every), store.nagIntervalMin, { str(R.string.fmt_minutes, it) }, 5, 5, 60) { set { store.nagIntervalMin = it } }
    Stepper(
        str(R.string.max_nags), store.maxNags, { "$it" }, 1, 1, 20,
        detail = str(R.string.max_nags_text, durationLabel(store.maxNags * store.nagIntervalMin)),
    ) { set { store.maxNags = it } }
    if (withCooldown) {
        Stepper(
            str(R.string.cooldown), store.cooldownMin, ::durationLabel, 30, 30, 8 * 60,
            detail = str(R.string.cooldown_text),
        ) { set { store.cooldownMin = it } }
    }
}
