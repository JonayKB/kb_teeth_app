package com.jonaykb.kbteeth.ui

import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.str

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jonaykb.kbteeth.data.Store
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

@Composable
fun HistoryScreen(version: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    @Suppress("UNUSED_EXPRESSION") version
    val p = Kb.colors
    val store = Store(context)
    val goal = store.dailyGoal
    val stats = Stats.of(store)
    val today = today()
    val days = (0L until 21L).map { today.minusDays(it) }
    var jokerInfo by remember { mutableStateOf(false) }
    if (jokerInfo) JokerDialog(stats) { jokerInfo = false }

    LazyColumn(
        modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Spacer(Modifier.height(12.dp))
            Eyebrow(str(R.string.history_eyebrow))
            Text(str(R.string.tab_history), style = MaterialTheme.typography.headlineLarge, color = p.ink)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile(str(R.string.history_streak), stats.streak(), "", str(R.string.history_days), Modifier.weight(1f), highlight = true)
                StatTile(str(R.string.history_best), stats.bestStreak(), "", str(R.string.history_days), Modifier.weight(1f))
                StatTile(str(R.string.history_7), stats.completeLast(7), "/7", str(R.string.history_complete), Modifier.weight(1f))
            }
        }
        item { MilestonesPanel(stats.streak(), stats.bestStreak()) }
        item {
            Panel {
                Eyebrow(str(R.string.history_calendar))
                MonthGrid(stats, today, onJoker = { jokerInfo = true })
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Legend(p.accent, if (goal == 1) str(R.string.legend_done) else str(R.string.legend_brushes, goal))
                    if (goal > 1) Legend(p.accent.copy(alpha = 0.35f), str(R.string.legend_half))
                    Legend(p.surfaceAlt, str(R.string.legend_none))
                    if (stats.jokers) Legend(p.warn, str(R.string.legend_joker)) { jokerInfo = true }
                }
            }
        }
        item {
            Panel {
                Eyebrow(str(R.string.history_habits))
                store.activeKinds().forEachIndexed { i, kind ->
                    if (i > 0) Hairline()
                    AverageRow(Glyphs.of(kind), kind.label, stats.averageMinute(kind), p.colorOf(kind))
                }
            }
        }
        item { Eyebrow(str(R.string.history_daily), Modifier.padding(top = 6.dp)) }
        items(days) { day ->
            val times = stats.byDay[day].orEmpty()
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(goal) { i ->
                        Box(
                            Modifier.size(10.dp).clip(CircleShape)
                                .background(if (i < times.size) p.accent else p.surfaceAlt)
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    dayLabel(day).replaceFirstChar { it.uppercase() },
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                    color = p.ink,
                )
                Text(
                    if (times.isEmpty()) "—" else times.joinToString("   ") { formatTime(it) },
                    style = MaterialTheme.typography.titleMedium,
                    color = if (times.isEmpty()) p.muted else p.ink,
                )
            }
            Hairline()
        }
        item { BottomBarSpace() }
    }
}

@Composable
private fun StatTile(label: String, value: Int, suffix: String, unit: String, modifier: Modifier, highlight: Boolean = false) {
    val p = Kb.colors
    Panel(modifier, color = if (highlight) p.ink else p.surface, padding = 16.dp) {
        Eyebrow(label, color = if (highlight) p.bg.copy(alpha = 0.7f) else p.muted)
        Column {
            Text("${countUp(value)}$suffix", style = MaterialTheme.typography.displaySmall, color = if (highlight) p.bg else p.ink)
            Text(unit, style = MaterialTheme.typography.bodySmall, color = if (highlight) p.bg.copy(alpha = 0.7f) else p.muted)
        }
    }
}

@Composable
private fun MonthGrid(stats: Stats, today: LocalDate, onJoker: () -> Unit) {
    val p = Kb.colors
    val start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(4)
    val jokers = stats.jokersUsed(today).toSet()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            str(R.string.weekday_initials).split(',').forEach {
                Text(
                    it, Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall, color = p.muted,
                )
            }
        }
        for (week in 0 until 5) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (d in 0 until 7) {
                    val day = start.plusDays((week * 7 + d).toLong())
                    val n = stats.count(day)
                    val future = day.isAfter(today)
                    val bg = when {
                        future -> Color.Transparent
                        n >= stats.goal -> p.accent
                        n >= 1 -> p.accent.copy(alpha = 0.35f)
                        else -> p.surfaceAlt
                    }
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(bg)
                            .then(
                                when {
                                    day == today -> Modifier.border(2.dp, p.ink, RoundedCornerShape(10.dp))
                                    day in jokers -> Modifier.border(2.dp, p.warn, RoundedCornerShape(10.dp))
                                        .clickable(onClickLabel = str(R.string.joker_how), onClick = onJoker)
                                    else -> Modifier
                                }
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            day.dayOfMonth.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = when {
                                future -> p.muted.copy(alpha = 0.4f)
                                n >= stats.goal -> p.onAccent
                                else -> p.ink.copy(alpha = 0.75f)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Legend(color: Color, label: String, onClick: (() -> Unit)? = null) {
    Row(
        if (onClick != null) Modifier.clickable(onClickLabel = str(R.string.joker_how), onClick = onClick) else Modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = Kb.colors.muted)
    }
}

@Composable
private fun AverageRow(glyph: androidx.compose.ui.graphics.vector.ImageVector, label: String, minute: Int?, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        GlyphBadge(glyph, tint, size = 36.dp)
        Spacer(Modifier.width(14.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Kb.colors.ink)
        Text(minute?.let { minutesLabel(it) } ?: "—", style = MaterialTheme.typography.titleLarge, color = Kb.colors.ink)
    }
}
