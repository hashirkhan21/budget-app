package com.hashir.hisaab.detect

import com.hashir.hisaab.data.Prefs

/** Works out which of your accounts an SMS is about, for the SMS reader and for SMS read from the Messages app's notifications. */
object SmsAccounts {
    private val builtIn = listOf("SadaPay", "NayaPay", "Easypaisa", "JazzCash", "UBL")

    /**
     * [known] is false when the account is only a guess ("Bank"), so the message is read with the strict
     * rules and waits in To confirm.
     */
    data class Pick(val account: String, val known: Boolean)

    fun pick(sender: String, text: String, p: Prefs.Snapshot): Pick? {
        // SMS sender names you tied to an account in that account's settings decide first.
        val s = sender.lowercase().filter { it.isLetterOrDigit() }
        p.smsSenders.entries.firstOrNull { (k, _) ->
            val key = k.lowercase().filter { it.isLetterOrDigit() }
            key.isNotEmpty() && (s == key || (key.length >= 3 && s.contains(key)))
        }?.let { (_, a) -> return Pick(a, true) }
        val known = (p.accounts + builtIn).distinct()
        // The sender's name (like "HBL") next, then the account the message names as yours.
        known.sortedByDescending { it.length }.firstOrNull { BankCatalog.mentions(sender, it) }?.let { return Pick(it, true) }
        BankCatalog.accountInText(text.replace(Regex("jazz cash", RegexOption.IGNORE_CASE), "JazzCash"), known)
            ?.let { return Pick(it, true) }
        val all = "$sender $text".lowercase()
        if (Regex("\\b(a/c|acct|account|wallet|debited|credited|ibft|raast)\\b").containsMatchIn(all)) return Pick("Bank", false)
        return null
    }
}
