package com.hashir.hisaab.reminders

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hashir.hisaab.HisaabApp
import com.hashir.hisaab.data.Periods
import com.hashir.hisaab.data.Repeat
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val kind = intent.getStringExtra(EXTRA_KIND) ?: return
        val id = intent.getLongExtra(EXTRA_ID, -1)
        if (id < 0) return
        val action = intent.action ?: return
        val app = context.applicationContext as HisaabApp
        val pending = goAsync()
        app.appScope.launch {
            try {
                val repo = app.repo
                when {
                    action.startsWith(ACTION_DONE) -> {
                        Notifier.cancel(context, AlarmScheduler.notificationId(kind, id))
                        if (kind == AlarmScheduler.KIND_TASK) {
                            repo.db.tasks().get(id)?.let { if (!it.done) repo.toggleTask(it) }
                        }
                    }
                    action.startsWith(ACTION_SNOOZE) -> {
                        Notifier.cancel(context, AlarmScheduler.notificationId(kind, id))
                        AlarmScheduler.snooze(context, kind, id)
                    }
                    action.startsWith(ACTION_FIRE) -> fire(context, kind, id, intent.getBooleanExtra(EXTRA_SNOOZE, false))
                }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun fire(context: Context, kind: String, id: Long, snooze: Boolean) {
        val repo = (context.applicationContext as HisaabApp).repo
        if (kind == AlarmScheduler.KIND_REMINDER) {
            val r = repo.db.reminders().get(id) ?: return
            if (r.deletedAt != null || (!r.enabled && !snooze)) return
            Notifier.reminder(context, kind, id, r.title, null)
            if (!snooze) {
                val next = Periods.nextOccurrence(r.at, r.repeat)
                if (next != null) repo.updateReminder(r.copy(at = next))
                else repo.db.reminders().update(r.copy(enabled = false))
            }
        } else {
            val t = repo.db.tasks().get(id) ?: return
            if (t.done || t.deletedAt != null) return
            Notifier.reminder(context, kind, id, t.title, t.notes.ifBlank { null })
        }
    }

    companion object {
        const val ACTION_FIRE = "com.hashir.hisaab.FIRE"
        const val ACTION_DONE = "com.hashir.hisaab.DONE"
        const val ACTION_SNOOZE = "com.hashir.hisaab.SNOOZE"
        const val EXTRA_KIND = "kind"
        const val EXTRA_ID = "id"
        const val EXTRA_SNOOZE = "snooze"

        fun actionIntent(ctx: Context, action: String, kind: String, id: Long): PendingIntent {
            val i = Intent(ctx, AlarmReceiver::class.java).apply {
                this.action = "$action.$kind.$id"
                putExtra(EXTRA_KIND, kind)
                putExtra(EXTRA_ID, id)
            }
            val code = AlarmScheduler.notificationId(kind, id) + (if (action == ACTION_DONE) 200_000_000 else 300_000_000)
            return PendingIntent.getBroadcast(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
