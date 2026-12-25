package com.hashir.hisaab.detect

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.hashir.hisaab.HisaabApp
import com.hashir.hisaab.data.TxnSource
import kotlinx.coroutines.launch

/** Optional. Reads incoming bank SMS when you turn it on in Settings. It never reads your old messages. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val app = context.applicationContext as HisaabApp
        if (!app.repo.prefs.now.smsEnabled) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val bySender = msgs.groupBy { it.displayOriginatingAddress ?: "SMS" }
        val pending = goAsync()
        app.appScope.launch {
            try {
                for ((sender, parts) in bySender) {
                    val text = parts.joinToString("") { it.displayMessageBody ?: "" }
                    if (!TxnParser.looksLikeMoney(text)) continue
                    // A clear payment SMS from a sender the app can't place still counts, under Bank, for you to confirm.
                    val pick = SmsAccounts.pick(sender, text, app.repo.prefs.now)
                        ?: (if (TxnParser.parse(text) != null) SmsAccounts.Pick("Bank", false) else continue)
                    val at = parts.first().timestampMillis.takeIf { it > 0 } ?: System.currentTimeMillis()
                    Detector.handle(TxnSource.SMS, sender, pick.account, text, at, key = "sms|$at", unlinked = !pick.known)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
