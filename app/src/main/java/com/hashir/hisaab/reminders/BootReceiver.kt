package com.hashir.hisaab.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hashir.hisaab.HisaabApp
import com.hashir.hisaab.detect.ListenerHealth
import kotlinx.coroutines.launch

/**
 * Alarms are wiped when the phone restarts or the clock changes, so put them back.
 * After a restart or an update, also reconnect the notification reader, which Android
 * doesn't always do by itself on phones with strict battery savers.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as HisaabApp
        val action = intent.action
        if (action == Intent.ACTION_MY_PACKAGE_REPLACED || action == Intent.ACTION_BOOT_COMPLETED) {
            ListenerHealth.nudge(context, reset = action == Intent.ACTION_MY_PACKAGE_REPLACED)
            com.hashir.hisaab.detect.KeepReadingService.start(context)
        }
        val pending = goAsync()
        app.appScope.launch {
            try {
                app.repo.rescheduleAll()
                if (action == Intent.ACTION_BOOT_COMPLETED) ListenerHealth.ensure(context)
            } finally { pending.finish() }
        }
    }
}
