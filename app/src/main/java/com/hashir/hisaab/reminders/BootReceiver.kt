package com.hashir.hisaab.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hashir.hisaab.HisaabApp
import kotlinx.coroutines.launch

/** Alarms are wiped when the phone restarts or the clock changes, so put them back. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as HisaabApp
        val pending = goAsync()
        app.appScope.launch {
            try { app.repo.rescheduleAll() } finally { pending.finish() }
        }
    }
}
