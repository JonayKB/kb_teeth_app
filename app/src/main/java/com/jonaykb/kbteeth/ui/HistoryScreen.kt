package com.jonaykb.kbteeth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jonaykb.kbteeth.data.Store
import java.time.LocalDate

@Composable
fun HistoryScreen(version: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    @Suppress("UNUSED_EXPRESSION") version
    val byDay = Store(context).brushes().groupBy { dateOf(it) }
    val today = LocalDate.now()
    val days = (0L until 30L).map { today.minusDays(it) }
    val complete = days.drop(1).take(7).count { (byDay[it]?.size ?: 0) >= 2 }

    LazyColumn(
        modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item {
            Text("Historial", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 16.dp))
            Text("Últimos 7 días (sin contar hoy): $complete/7 días con 2 lavados")
            Text(" ")
        }
        items(days) { day ->
            val times = byDay[day].orEmpty()
            val icon = when {
                times.size >= 2 -> "✅"
                times.size == 1 -> "🟡"
                day == today -> "⏳"
                else -> "❌"
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text("$icon ${dayLabel(day)}", Modifier.weight(1f))
                Text(if (times.isEmpty()) "—" else times.joinToString("  ") { formatTime(it) })
            }
            HorizontalDivider()
        }
    }
}
