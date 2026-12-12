package com.hashir.hisaab.detect

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.hashir.hisaab.data.TxnSource
import com.hashir.hisaab.repo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Android hands this service each new notification. It ignores every app except the banking
 * apps you list in Settings, so it does nothing (and uses no battery) the rest of the time.
 * Nothing it reads leaves the phone, except the transactions you keep, which sync to your Sheet.
 */
class BankNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        val prefs = repo.prefs.now
        val account = prefs.watchedApps[pkg]
        if (account == null && !prefs.learnMode) return

        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val ex = n.extras ?: return
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = ex.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val full = listOf(title, body).filter { it.isNotBlank() }.joinToString("\n")
        if (full.isBlank()) return
        // In learn mode, other apps are only logged when the text mentions an amount.
        if (account == null && !TxnParser.looksLikeMoney(full)) return

        scope.launch {
            Detector.handle(TxnSource.NOTIFICATION, pkg, account, full, sbn.postTime)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
