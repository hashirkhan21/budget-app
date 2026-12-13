package com.hashir.hisaab.detect

import com.hashir.hisaab.data.DetectionEntry
import com.hashir.hisaab.data.TxnType
import com.hashir.hisaab.repo
import java.security.MessageDigest

/** Shared by the notification reader and the SMS reader. Everything stays on the phone. */
object Detector {
    private const val TWO_DAYS = 2L * 24 * 3600 * 1000

    suspend fun handle(source: String, sender: String, account: String?, text: String, at: Long) {
        val r = repo
        val hash = sha1("$sender|$text")
        if (r.db.detection().seen(hash, at - TWO_DAYS) > 0) return
        val parsed = if (account != null) TxnParser.parse(text, fromWallet = true) else null
        var txnId: String? = null
        if (parsed != null && account != null) {
            txnId = r.addDetected(
                amount = parsed.amount, isIncome = parsed.isIncome, merchant = parsed.merchant,
                account = account, source = source, at = at, rawText = text,
                forcePending = !parsed.sure,
            )?.id
        }
        r.db.detection().insert(
            DetectionEntry(
                source = source, sender = sender, text = text, at = at, hash = hash,
                parsedAmount = parsed?.amount,
                parsedType = parsed?.let { if (it.isIncome) TxnType.INCOME else TxnType.EXPENSE },
                txnId = txnId,
            )
        )
    }

    /** Hides long digit runs (account, card and phone numbers) before you copy a message to share it. */
    fun mask(text: String): String =
        text.replace(Regex("\\d[\\d -]{8,}\\d")) { m ->
            val digits = m.value.filter { it.isDigit() }
            "•••• " + digits.takeLast(4)
        }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
