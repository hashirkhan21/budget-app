package com.hashir.hisaab.data

/**
 * The same payment often arrives more than once: as an SMS and as the app's notification, as an email a
 * while later, or as a bill the app added on its due day and the bank's alert for it. Two real payments
 * of the same amount are kept.
 *
 * - A transaction number (TID, reference, RRN) decides when both alerts have one: the same number is
 *   the same payment, different numbers are two payments.
 * - Another channel (SMS, notification, email) within 45 minutes is the same payment, on the same account
 *   (or "Bank", where an SMS from an unknown sender lands), unless the payees clearly differ.
 * - A payment you typed in yourself counts within 30 minutes on the same account.
 * - A bill the app added counts for the bank's alert of the same amount on the same account that day.
 * - The same channel and account within 2 minutes is the same payment's second alert, unless the payees
 *   differ (Rs 1,500 to Ali, then Rs 1,500 to Sara, are two payments).
 */
object Dedupe {
    const val NEAR = 2 * 60 * 1000L
    const val MANUAL = 30 * 60 * 1000L
    const val CROSS = 45 * 60 * 1000L
    const val BILL = 20 * 3600 * 1000L
    /** How far either side of a new payment the app looks for one it may repeat. */
    const val WINDOW = BILL
    /** How long the same transaction number can show up again (a late email, say). */
    private const val SAME_REF = 3L * 24 * 3600 * 1000
    private val detected = setOf(TxnSource.SMS, TxnSource.NOTIFICATION, TxnSource.EMAIL)

    /** A payment the app is about to add. [ref] is its transaction number, if the alert had one. */
    data class Incoming(
        val type: String, val account: String, val source: String, val at: Long,
        val merchant: String = "", val ref: String? = null,
    )

    /**
     * [candidates] are kept transactions of the same amount near [n]'s time; [refs] has the transaction
     * number read from each one's alert, by id.
     */
    fun isDuplicate(candidates: List<Txn>, refs: Map<String, String?>, n: Incoming): Boolean =
        candidates.any { c -> same(c, refs[c.id], n) }

    private fun same(c: Txn, cRef: String?, n: Incoming): Boolean {
        if (c.deleted || c.type != n.type) return false
        val dt = kotlin.math.abs(c.timestamp - n.at)
        if (cRef != null && n.ref != null) return cRef == n.ref && dt <= SAME_REF
        // Two bills are two bills, even with the same amount and day.
        if (c.source == TxnSource.RECURRING && n.source == TxnSource.RECURRING) return false
        if (c.source == TxnSource.RECURRING || n.source == TxnSource.RECURRING)
            return dt <= BILL && accountsMatch(c.account, n.account)
        if (c.source == TxnSource.MANUAL || n.source == TxnSource.MANUAL)
            return dt <= MANUAL && c.account.equals(n.account, true)
        if (c.source == n.source)
            return dt <= NEAR && c.account.equals(n.account, true) && payeesSame(c.merchant, n.merchant)
        if (c.source in detected && n.source in detected)
            return dt <= CROSS && accountsMatch(c.account, n.account) && payeesCompatible(c.merchant, n.merchant)
        return false
    }

    private fun accountsMatch(a: String, b: String) =
        a.equals(b, true) || a.equals("Bank", true) || b.equals("Bank", true)

    private fun words(s: String) = s.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 3 }.toSet()
    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** The same app's two alerts name the payee the same way. */
    private fun payeesSame(a: String, b: String): Boolean {
        val x = norm(a); val y = norm(b)
        return x.isEmpty() || y.isEmpty() || x == y || x.contains(y) || y.contains(x)
    }

    /** Different channels word the payee differently ("ALI KHAN" and "Ali Khan via Raast"), so one shared word is enough. */
    private fun payeesCompatible(a: String, b: String): Boolean {
        if (payeesSame(a, b)) return true
        val x = words(a); val y = words(b)
        return x.isEmpty() || y.isEmpty() || x.any { it in y }
    }

    /**
     * Money that left one of your accounts and arrived in another: the opposite of [n] (same amount, within
     * 45 minutes, a different account) when one of the two alerts names the other account. Both become one
     * transfer instead of spending plus income.
     */
    fun transferPartner(candidates: List<Txn>, texts: Map<String, String>, n: Incoming, text: String, mentions: (String, String) -> Boolean): Txn? {
        if (n.type == TxnType.TRANSFER || n.source !in detected || generic(n.account)) return null
        return candidates.firstOrNull { c ->
            !c.deleted && c.source in detected && c.type != n.type && c.type != TxnType.TRANSFER &&
                !c.account.equals(n.account, true) && !generic(c.account) &&
                kotlin.math.abs(c.timestamp - n.at) <= CROSS &&
                (mentions(text, c.account) || texts[c.id]?.let { mentions(it, n.account) } == true)
        }
    }

    private fun generic(a: String) = a.equals("Bank", true) || a.equals("Cash", true)
}
