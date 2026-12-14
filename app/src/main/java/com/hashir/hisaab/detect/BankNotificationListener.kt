package com.hashir.hisaab.detect

import android.app.Notification
import android.os.Build
import android.os.Parcelable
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

    override fun onListenerConnected() {
        super.onListenerConnected()
        ListenerHealth.connected = true
        ListenerHealth.connectedAt = System.currentTimeMillis()
        // Pick up payment notifications that arrived while the reader was disconnected.
        // Ones already read are skipped, because the detector remembers what it has seen.
        try {
            activeNotifications?.forEach { handle(it) }
        } catch (_: Exception) { }
    }

    override fun onListenerDisconnected() {
        ListenerHealth.connected = false
        super.onListenerDisconnected()
        // Ask Android to connect again. Nothing heavier here, so it can't loop.
        try { NotificationListenerService.requestRebind(android.content.ComponentName(this, BankNotificationListener::class.java)) } catch (_: Exception) { }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        handle(sbn)
    }

    private fun handle(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        val prefs = repo.prefs.now
        val account = prefs.watchedApps[pkg] ?: accountByName(pkg, prefs.accounts)
        if (account == null && !prefs.learnMode) return

        val n = sbn.notification ?: return
        val full = readText(n)
        if (full.isBlank()) return
        // A group summary usually repeats its children, so only use it when it carries the details itself.
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0 && !TxnParser.looksLikeMoney(full)) return
        // In learn mode, other apps are only logged when the text mentions an amount.
        if (account == null && !TxnParser.looksLikeMoney(full)) return

        ListenerHealth.lastSeenAt = System.currentTimeMillis()

        // An inbox-style notification ("3 new alerts") lists one payment per line. Each line is read on
        // its own, so newer lines aren't lost behind the first amount. When the same list is shown again
        // with a line added, the lines already read have the same key and are skipped.
        val lines = (n.extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES) ?: emptyArray())
            .map { it.toString().trim() }.filter { TxnParser.looksLikeMoney(it) }
        if (lines.size >= 2) {
            // A group summary whose payments also arrive as their own notifications adds nothing new.
            if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0 && hasChildren(sbn)) return
            val title = (n.extras?.getCharSequence(Notification.EXTRA_TITLE) ?: "").toString().trim()
            val seen = mutableMapOf<String, Int>()
            for (line in lines) {
                val k = seen.getOrDefault(line, 0)
                seen[line] = k + 1
                val text = if (title.isNotEmpty()) "$title\n$line" else line
                val key = "${sbn.key}|line|$line|$k"
                scope.launch { Detector.handle(TxnSource.NOTIFICATION, pkg, account, text, sbn.postTime, key) }
            }
            return
        }

        // The app's own time for the alert stays the same when the same notification is shown again,
        // and differs for a new payment, even one worded the same.
        val key = "${sbn.key}|${if (n.`when` > 0) n.`when` else sbn.postTime}"
        scope.launch {
            Detector.handle(TxnSource.NOTIFICATION, pkg, account, full, sbn.postTime, key)
        }
    }

    private fun hasChildren(sbn: StatusBarNotification): Boolean = try {
        activeNotifications?.any {
            it.packageName == sbn.packageName && it.groupKey == sbn.groupKey && it.key != sbn.key &&
                (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
        } ?: false
    } catch (_: Exception) { false }

    /** Matches an app whose package name contains an account name, like com.sadapay.app for SadaPay. */
    private fun accountByName(pkg: String, accounts: List<String>): String? {
        val p = pkg.lowercase()
        return accounts.firstOrNull { a ->
            val key = a.lowercase().filter { it.isLetterOrDigit() }
            key.length >= 5 && key != "cash" && p.contains(key)
        }
    }

    /** Joins every text field the app may have used: title, text, expanded text, inbox lines and chat messages. */
    private fun readText(n: Notification): String {
        val ex = n.extras ?: return ""
        val parts = mutableListOf<String>()
        fun add(v: CharSequence?) {
            val s = v?.toString()?.trim().orEmpty()
            if (s.isNotEmpty() && parts.none { it.contains(s) }) {
                parts.removeAll { s.contains(it) }
                parts.add(s)
            }
        }
        add(ex.getCharSequence(Notification.EXTRA_TITLE_BIG) ?: ex.getCharSequence(Notification.EXTRA_TITLE))
        add(ex.getCharSequence(Notification.EXTRA_BIG_TEXT))
        add(ex.getCharSequence(Notification.EXTRA_TEXT))
        ex.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { add(it) }
        add(ex.getCharSequence(Notification.EXTRA_SUB_TEXT))
        add(ex.getCharSequence(Notification.EXTRA_SUMMARY_TEXT))
        add(ex.getCharSequence(Notification.EXTRA_INFO_TEXT))
        @Suppress("DEPRECATION")
        val msgs: Array<Parcelable>? = if (Build.VERSION.SDK_INT >= 33)
            ex.getParcelableArray(Notification.EXTRA_MESSAGES, Parcelable::class.java)
        else ex.getParcelableArray(Notification.EXTRA_MESSAGES)
        msgs?.forEach { m -> (m as? android.os.Bundle)?.getCharSequence("text")?.let { add(it) } }
        if (parts.isEmpty()) add(n.tickerText)
        return parts.joinToString("\n")
    }

    override fun onDestroy() {
        ListenerHealth.connected = false
        scope.cancel()
        super.onDestroy()
    }
}
