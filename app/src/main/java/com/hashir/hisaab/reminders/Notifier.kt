package com.hashir.hisaab.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.hashir.hisaab.MainActivity
import com.hashir.hisaab.R
import com.hashir.hisaab.data.Money
import com.hashir.hisaab.data.Txn
import com.hashir.hisaab.data.TxnType

object Notifier {
    const val CH_REMINDERS = "reminders"
    const val CH_BUDGET = "budget"
    const val CH_DETECTED = "detected"
    const val CH_BILLS = "bills"
    const val CH_RECAP = "recap"

    const val EXTRA_OPEN = "open"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CH_REMINDERS, "Tasks and reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Reminders you set and tasks with a time"
                    enableVibration(true)
                },
                NotificationChannel(CH_BUDGET, "Budget alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "When a category reaches 80% or 100% of its budget"
                },
                NotificationChannel(CH_DETECTED, "New transactions found", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Payments picked up from your banking apps, waiting for you to confirm"
                },
                NotificationChannel(CH_BILLS, "Bills due", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Recurring bills coming up"
                },
                NotificationChannel(CH_RECAP, "Monthly summary", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "A short summary when a budget month ends"
                },
            )
        )
    }

    private fun canPost(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(ctx).areNotificationsEnabled()
    }

    fun openApp(ctx: Context, open: String, requestCode: Int): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN, open)
        }
        return PendingIntent.getActivity(ctx, requestCode, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    @Suppress("MissingPermission")
    private fun post(ctx: Context, id: Int, n: NotificationCompat.Builder) {
        if (!canPost(ctx)) return
        NotificationManagerCompat.from(ctx).notify(id, n.build())
    }

    fun cancel(ctx: Context, id: Int) = NotificationManagerCompat.from(ctx).cancel(id)

    /** A reminder or task notification with Done and Snooze buttons. */
    fun reminder(ctx: Context, kind: String, itemId: Long, title: String, text: String?) {
        val notifId = AlarmScheduler.notificationId(kind, itemId)
        val b = NotificationCompat.Builder(ctx, CH_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text ?: if (kind == AlarmScheduler.KIND_TASK) "Task due now" else "Reminder")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, if (kind == AlarmScheduler.KIND_TASK) "tasks" else "reminders", notifId))
            .addAction(0, "Done", AlarmReceiver.actionIntent(ctx, AlarmReceiver.ACTION_DONE, kind, itemId))
            .addAction(0, "Snooze 10 min", AlarmReceiver.actionIntent(ctx, AlarmReceiver.ACTION_SNOOZE, kind, itemId))
        if (!text.isNullOrBlank()) b.setStyle(NotificationCompat.BigTextStyle().bigText(text))
        post(ctx, notifId, b)
    }

    fun budgetAlert(ctx: Context, categoryId: Long, title: String, text: String) {
        post(ctx, 300_000 + categoryId.toInt(), NotificationCompat.Builder(ctx, CH_BUDGET)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, "home", 3)))
    }

    fun bill(ctx: Context, id: Long, title: String, text: String) {
        post(ctx, 400_000 + id.toInt(), NotificationCompat.Builder(ctx, CH_BILLS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, "home", 4)))
    }

    fun recap(ctx: Context, title: String, text: String) {
        post(ctx, 600_000, NotificationCompat.Builder(ctx, CH_RECAP)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, "reports", 6)))
    }

    /** One grouped notification for everything waiting in the inbox. */
    fun detected(ctx: Context, t: Txn, currency: String) {
        val verb = if (t.type == TxnType.INCOME) "Received" else "Spent"
        val where = if (t.merchant.isNotBlank()) " · ${t.merchant}" else ""
        post(ctx, 500_000, NotificationCompat.Builder(ctx, CH_DETECTED)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(
                if (t.type == TxnType.TRANSFER) "Moved ${Money.fmt(t.amount, currency)} from ${t.account} to ${t.toAccount}"
                else "$verb ${Money.fmt(t.amount, currency)} on ${t.account}"
            )
            .setContentText("Tap to confirm$where")
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, "inbox", 5)))
    }
}
