package com.jonaykb.kbteeth.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jonaykb.kbteeth.data.Kind
import com.jonaykb.kbteeth.social.Social

/** Recibe los avisos programados por [Planner]. No exportado. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Planner.ACTION_REMINDER -> {
                val kind = intent.getStringExtra(Planner.EXTRA_KIND)
                    ?.let { runCatching { Kind.valueOf(it) }.getOrNull() } ?: return
                Reminders.fire(context, kind)
            }
            Planner.ACTION_TICK, BrushChange.ACTION_DUE, Rinse.ACTION_DUE, WeeklySummary.ACTION_DUE -> Planner.replan(context)
            BrushChange.ACTION_CHANGED -> BrushChange.markChanged(context)
            BrushChange.ACTION_SNOOZE -> BrushChange.snooze(context)
            Social.ACTION_POLL -> {
                val pending = goAsync()
                Social.check(context, sync = false)
                Social.syncSoon(context, force = true) { pending.finish() }
            }
        }
    }
}

/** Eventos del sistema (reinicio, cambio de alarma, cambio de hora...) que obligan a recalcular. */
class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Planner.replan(context)
    }
}
