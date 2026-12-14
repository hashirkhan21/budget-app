package com.hashir.hisaab.detect

/**
 * Reads a payment notification, SMS or email and pulls out the amount, whether money went
 * out or came in, and who it was with. It works on wording, not on one app's exact format,
 * so it handles most Pakistani bank and wallet alerts. To fix a message it gets wrong, add
 * words to the lists below, or try the message in Settings > Detection > Test a message.
 */
object TxnParser {
    /** [sure] is false when the message gave no clue which way the money went, so it waits for you to check. */
    data class Parsed(val amount: Long, val isIncome: Boolean, val merchant: String, val sure: Boolean = true)

    private val opt = setOf(RegexOption.IGNORE_CASE)

    /** Messages that mention money but aren't a completed payment. */
    private val skip = Regex(
        "\\b(otp|one[- ]?time|verification code|passcode|do not share|never share|log ?in|sign ?in|" +
            "failed|unsuccessful|declined|insufficient|request(?:ed)? (?:money|payment)|requesting|" +
            "offer|avail(?!\\.?\\s*(?:limit|lmt|bal))|win|chance|discount|promo|cashback upto|limited time|due date|bill is due|reminder)\\b",
        opt
    )

    private val amountRe = Regex(
        "\\b(?:rs|pkr)\\.?\\s*:?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)|([0-9][0-9,]*(?:\\.[0-9]{1,2})?)\\s*(?:rs|pkr)\\b",
        opt
    )

    /** An amount with no Rs or PKR next to it, like "You sent 1,500 to Ali". Only used for listed wallet apps. */
    private val bareAmountRe = Regex(
        "\\b(?:amount|amt|sent|paid|received|transferred|of|for)\\s*:?\\s*([0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]{1,2})?|[0-9]{1,7}(?:\\.[0-9]{1,2})?)\\b",
        opt
    )

    private val expenseWords = listOf(
        "sent", "paid", "debited", "debit of", "transferred", "transfer of", "transfer to", "withdrawn",
        "withdrawal", "purchase", "purchased", "spent", "payment of", "payment to", "made a payment",
        "deducted", "charged", "bill paid", "bill payment", "mobile load", "easyload", "top-up", "topup",
        "top up", "from your", "you have paid", "pos txn", "atm", "you sent", "money sent", "paid to", "sent to",
        "transfer successful", "successfully transferred", "transfer completed", "payment successful", "debit alert",
        "debit", "outgoing", "card transaction", "online transaction", "spent at",
    )

    private val incomeWords = listOf(
        "received", "credited", "credit of", "deposited", "deposit of", "added to your", "refund",
        "refunded", "cashback", "sent you", "has sent", "transferred to your", "sent to your",
        "you got", "incoming", "salary", "into your", "you received", "money received", "received from",
        "credit alert", "has been added", "added money", "top-up received",
    )

    /** Phrases that settle the direction on their own, ahead of the general words above. */
    private val sureExpense = listOf(
        "you sent", "you have sent", "you've sent", "you paid", "you have paid", "you've paid", "paid to",
        "spent at", "debited from your", "deducted from your",
    )
    private val sureIncome = listOf(
        "received from", "you received", "you have received", "you've received", "you got", "you've got",
        "credited to your", "sent you", "has sent you", "added to your",
    )

    fun looksLikeMoney(text: String) = amountRe.containsMatchIn(text)

    /** Safety and help lines banks add to real alerts, like "Never share your OTP" or "For queries call...". */
    private val footer = Regex(
        "\\b(never (?:share|disclose|ask)|do not (?:share|disclose)|don'?t (?:share|disclose)|will never|beware|" +
            "fraud|scam|for (?:any )?(?:quer(?:y|ies)|complaints?|help|assistance)|call us|helpline|" +
            "contact (?:us|cent(?:er|re)))\\b",
        opt
    )

    /**
     * Drops those lines before reading, so a footer can't make a real payment look like an OTP or a
     * scam warning. A line that also has an amount in it is kept, so a real OTP message is still skipped.
     */
    fun withoutFooters(raw: String): String =
        raw.replace(Regex("\\b(rs|pkr)\\.\\s*", opt)) { "${it.groupValues[1]} " }
            .split(Regex("(?<=[.!?])\\s+|\\n+"))
            .filter { line -> !footer.containsMatchIn(line) || amountRe.containsMatchIn(line) }
            .joinToString(" ")

    /**
     * [fromWallet] is true for the banking apps you listed. Their alerts are trusted a little more:
     * an amount without Rs is accepted, and an alert with no clue about direction is kept as spending
     * for you to check rather than dropped.
     */
    fun parse(raw: String, fromWallet: Boolean = false): Parsed? {
        val text = withoutFooters(raw).replace(Regex("\\s+"), " ")
        if (skip.containsMatchIn(text)) return null
        val amount = findAmount(text) ?: (if (fromWallet) findBareAmount(text) else null) ?: return null
        if (amount <= 0) return null

        val lower = text.lowercase().replace('\u2019', '\'')
            .replace("credit card", "creditcard")
            .replace("debit card", "debitcard")
        val se = earliest(lower, sureExpense)
        val si = earliest(lower, sureIncome)
        val e = if (se != null || si != null) se else earliest(lower, expenseWords)
        val i = if (se != null || si != null) si else earliest(lower, incomeWords)
        val isIncome = when {
            e == null && i == null ->
                return if (fromWallet) Parsed(amount, false, merchant(text, false), sure = false) else null
            e == null -> true
            i == null -> false
            else -> i <= e
        }
        return Parsed(amount, isIncome, merchant(text, isIncome))
    }

    private fun findAmount(text: String): Long? {
        for (m in amountRe.findAll(text)) {
            val before = text.substring(maxOf(0, m.range.first - 22), m.range.first).lowercase()
            if ("bal" in before || "limit" in before || "available" in before || "avl" in before) continue
            val num = (m.groups[1]?.value ?: m.groups[2]?.value ?: continue).replace(",", "")
            return com.hashir.hisaab.data.Money.parse(num) ?: continue
        }
        return null
    }

    private fun findBareAmount(text: String): Long? {
        for (m in bareAmountRe.findAll(text)) {
            val before = text.substring(maxOf(0, m.range.first - 22), m.range.first).lowercase()
            if ("bal" in before || "limit" in before || "available" in before) continue
            val v = com.hashir.hisaab.data.Money.parse(m.groupValues[1]) ?: continue
            if (v > 0) return v
        }
        return null
    }

    private fun earliest(text: String, words: List<String>): Int? =
        words.mapNotNull { w ->
            Regex("(?<![a-z])" + Regex.escape(w) + "(?![a-z])").find(text)?.range?.first
        }.minOrNull()

    private val stops = Regex(
        "\\s+(?:on|via|from|ref|reference|using|with|at|for|has|have|is|was|successfully|account|a/c|wallet|" +
            "transaction|txn|tid|id|dated|date|through|in|of|rs|pkr)\\b|[.,;:()\\[\\]|]",
        opt
    )

    private fun merchant(text: String, isIncome: Boolean): String {
        val lead = if (isIncome) "from" else "(?:to|at)"
        val m = Regex("\\b$lead\\s+([A-Za-z0-9][A-Za-z0-9&'\\- ]{1,60})", opt).findAll(text)
        for (hit in m) {
            var name = hit.groupValues[1]
            stops.find(" $name")?.let { stop -> name = " $name".substring(0, stop.range.first).trim() }
            name = name.trim()
            val l = name.lowercase()
            if (name.length < 2 || l.startsWith("your") || l.startsWith("you ") || l == "you" ||
                l.startsWith("the ") || l.first().isDigit()
            ) continue
            return name.take(30)
        }
        return ""
    }
}
