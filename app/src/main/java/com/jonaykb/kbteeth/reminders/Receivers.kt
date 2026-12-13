package com.jonaykb.kbteeth.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jonaykb.kbteeth.data.Kind

/** Recibe los avisos programados por [Planner]. No exportado. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Planner.ACTION_REMINDER -> {
                val kind = intent.getStringExtra(Planner.EXTRA_KIND)
                    ?.let { runCatching { Kind.valueOf(it) }.getOrNull() } ?: return
                Reminders.fire(context, kind)
            }
            Planner.ACTION_TICK -> Planner.replan(context)
        }
    }
}

/** Eventos del sistema (reinicio, cambio de alarma, cambio de hora...) que obligan a recalcular. */
class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Planner.replan(context)
    }
}
