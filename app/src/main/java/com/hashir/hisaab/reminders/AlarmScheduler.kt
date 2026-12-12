package com.hashir.hisaab.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.hashir.hisaab.data.Reminder
import com.hashir.hisaab.data.TaskItem

/**
 * Uses one exact alarm per reminder. The phone stays asleep until that moment, which is the
 * most battery-friendly way to get a notification on time (no polling, no background service).
 */
object AlarmScheduler {
    const val KIND_REMINDER = "R"
    const val KIND_TASK = "T"

    fun notificationId(kind: String, id: Long): Int =
        (if (kind == KIND_TASK) 1_000_000 else 0) + id.toInt()

    private fun requestCode(kind: String, id: Long, snooze: Boolean) =
        notificationId(kind, id) + (if (snooze) 100_000_000 else 0)

    private fun pending(ctx: Context, kind: String, id: Long, snooze: Boolean, flags: Int): PendingIntent? {
        val i = Intent(ctx, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_FIRE + ".$kind.$id" + (if (snooze) ".s" else "")
            putExtra(AlarmReceiver.EXTRA_KIND, kind)
            putExtra(AlarmReceiver.EXTRA_ID, id)
            putExtra(AlarmReceiver.EXTRA_SNOOZE, snooze)
        }
        return PendingIntent.getBroadcast(ctx, requestCode(kind, id, snooze), i, flags or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun set(ctx: Context, kind: String, id: Long, at: Long, snooze: Boolean = false) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = pending(ctx, kind, id, snooze, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun cancel(ctx: Context, kind: String, id: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        for (s in listOf(false, true)) {
            pending(ctx, kind, id, s, PendingIntent.FLAG_NO_CREATE)?.let { am.cancel(it); it.cancel() }
        }
    }

    fun scheduleReminder(ctx: Context, r: Reminder) {
        if (r.enabled && r.at > System.currentTimeMillis()) set(ctx, KIND_REMINDER, r.id, r.at)
        else cancel(ctx, KIND_REMINDER, r.id)
    }

    fun cancelReminder(ctx: Context, id: Long) = cancel(ctx, KIND_REMINDER, id)

    fun scheduleTask(ctx: Context, t: TaskItem) {
        val at = t.dueAt
        if (!t.done && t.remind && t.hasTime && at != null && at > System.currentTimeMillis()) set(ctx, KIND_TASK, t.id, at)
        else cancel(ctx, KIND_TASK, t.id)
    }

    fun cancelTask(ctx: Context, id: Long) = cancel(ctx, KIND_TASK, id)

    fun snooze(ctx: Context, kind: String, id: Long, minutes: Int = 10) =
        set(ctx, kind, id, System.currentTimeMillis() + minutes * 60_000L, snooze = true)
}
