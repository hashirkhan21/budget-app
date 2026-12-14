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
                    val account = accountFor(sender, text, app.repo.prefs.now.accounts)
                        ?: (if (TxnParser.parse(text) != null) "Bank" else continue)
                    val at = parts.first().timestampMillis.takeIf { it > 0 } ?: System.currentTimeMillis()
                    Detector.handle(TxnSource.SMS, sender, account, text, at, key = "sms|$at")
                }
            } finally {
                pending.finish()
            }
        }
    }

    private fun accountFor(sender: String, text: String, accounts: List<String>): String? {
        val s = "$sender $text".lowercase()
        // Your own accounts first, so a bank you added (like HBL) gets its SMS.
        // The sender's name (like "HBL") decides first, then the message text.
        val byLength = accounts.sortedByDescending { it.length }
        byLength.firstOrNull { BankCatalog.mentions(sender, it) }?.let { return it }
        byLength.firstOrNull { BankCatalog.mentions(text, it) }?.let { return it }
        return when {
            "sadapay" in s -> "SadaPay"
            "nayapay" in s -> "NayaPay"
            "easypaisa" in s -> "Easypaisa"
            "jazzcash" in s || "jazz cash" in s -> "JazzCash"
            Regex("\\bubl\\b").containsMatchIn(s) -> "UBL"
            Regex("\\b(a/c|acct|account|wallet|debited|credited|ibft|raast)\\b").containsMatchIn(s) -> "Bank"
            else -> null
        }
    }
}
