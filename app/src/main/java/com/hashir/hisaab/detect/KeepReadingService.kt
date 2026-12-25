package com.hashir.hisaab.detect

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.hashir.hisaab.MainActivity
import com.hashir.hisaab.R
import com.hashir.hisaab.repo

/**
 * Keeps Hisaab running quietly so Android (Samsung and Xiaomi most of all) doesn't stop the payment
 * reader and leave you reconnecting it. It shows one silent notification, does no work of its own and
 * uses next to no battery. Turn it off in Settings > Find payments.
 */
class KeepReadingService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!repo.prefs.now.keepReading) { stopSelf(); return START_NOT_STICKY }
        channel(this)
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Reading payment alerts")
            .setContentText("Keeps Hisaab from being stopped. Hide it in Android's notification settings.")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(open)
            .build()
        try {
            ServiceCompat.startForeground(
                this, ID, n,
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
            )
        } catch (_: Exception) {
            stopSelf()
        }
        return START_STICKY
    }

    companion object {
        private const val CHANNEL = "reader"
        private const val ID = 7001

        private fun channel(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Payment reader running", NotificationManager.IMPORTANCE_MIN).apply {
                        description = "A silent notification that keeps payment reading on. You can hide it here."
                        setShowBadge(false)
                    }
                )
            }
        }

        /** Starts it when it's turned on and notification access is on. Android may refuse from the background; that's fine. */
        fun start(ctx: Context) {
            if (!repo.prefs.now.keepReading || !ListenerHealth.hasAccess(ctx)) return
            try {
                androidx.core.content.ContextCompat.startForegroundService(ctx, Intent(ctx, KeepReadingService::class.java))
            } catch (_: Exception) { }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, KeepReadingService::class.java))
        }
    }
}
