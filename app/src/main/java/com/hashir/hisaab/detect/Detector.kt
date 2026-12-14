package com.hashir.hisaab.detect

import com.hashir.hisaab.data.DetectionEntry
import com.hashir.hisaab.data.TxnType
import com.hashir.hisaab.repo
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest

/** Shared by the notification reader and the SMS reader. Everything stays on the phone. */
object Detector {
    private const val TWO_DAYS = 2L * 24 * 3600 * 1000

    /**
     * One message at a time, so a notification and its group summary, or an SMS and the app's alert
     * arriving in the same second, can't both pass the checks before either is saved.
     */
    private val lock = Mutex()

    /**
     * [key] tells one delivery from another: the notification's key and time, or the SMS's arrival time.
     * The same alert shown again (after a reconnect, say) has the same key and is skipped, while a second
     * payment with identical wording, like two "You sent Rs 500 to Ali" in a day, has its own key and is kept.
     */
    suspend fun handle(source: String, sender: String, account: String?, text: String, at: Long, key: String) =
        lock.withLock { handleLocked(source, sender, account, text, at, key) }

    fun hashOf(sender: String, text: String, key: String): String = sha1("$sender|$text|$key")

    private suspend fun handleLocked(source: String, sender: String, account: String?, text: String, at: Long, key: String) {
        val r = repo
        val hash = hashOf(sender, text, key)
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

    /**
     * Reads a logged message again for [account], after you tell the app which account an app belongs to,
     * so the payment that made you add the app isn't lost. It waits in Inbox for you to confirm.
     */
    suspend fun reprocess(e: DetectionEntry, account: String): Boolean = lock.withLock {
        if (e.txnId != null) return@withLock false
        val parsed = TxnParser.parse(e.text, fromWallet = true) ?: return@withLock false
        val t = repo.addDetected(
            amount = parsed.amount, isIncome = parsed.isIncome, merchant = parsed.merchant,
            account = account, source = e.source, at = e.at, rawText = e.text, forcePending = true,
        ) ?: return@withLock false
        repo.db.detection().linkTxn(e.id, t.id, parsed.amount, if (parsed.isIncome) TxnType.INCOME else TxnType.EXPENSE)
        true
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
