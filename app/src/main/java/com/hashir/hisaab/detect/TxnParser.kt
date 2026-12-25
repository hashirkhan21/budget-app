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

    /** Messages that mention money but aren't a completed payment, wherever the words appear. */
    private val skip = Regex(
        "\\b(otp|one[- ]?time (?:password|pin|code)|verification code|passcode|" +
            "failed|unsuccessful|declined|insufficient|request(?:ed)? (?:money|payment)|requesting|(?:a |money |payment )request (?:of|for)|" +
            "being processed|in process|under process|is pending|will be (?:debited|credited|deducted)|" +
            "to be paid|pay by|payable|is due|due on|due date|bill is due)\\b",
        opt
    )

    /** Words that make a message look like an ad or a warning, but only count when nothing says a payment went through. */
    private val softSkip = Regex(
        "\\b(do not share|never share|log ?in|sign ?in|offer|avail(?!\\.?\\s*(?:limit|lmt|bal))|win|chance|discount|promo|" +
            "cashback upto|limited time|reminder|scheduled)\\b",
        opt
    )

    /** Signs that a payment really happened, which outweigh [softSkip]. */
    private val done = Regex(
        "\\b(debited|credited|deducted|received|completed|has been (?:sent|paid|transferred|added)|successful(?:ly)?|" +
            "you (?:have )?(?:sent|paid)|(?:was |been |is )?paid|sent you|transferred)\\b",
        opt
    )

    /** A failed payment put back is money in, not a failure to skip. */
    private val reversal = Regex("\\b(reversed|reversal|refunded|credited (?:back|against)|returned to your)\\b", opt)

    /** Phrases where someone else paid you, which read like spending word by word. */
    private val toYou = Regex(
        "\\b(?:paid you|sent you|transferred to you|to you by|sent (?:rs\\.?|pkr)?\\s*[0-9][0-9,.]*\\s*(?:rs|pkr)?\\s*to you)\\b", opt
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

    fun looksLikeMoney(text: String) = amountRe.containsMatchIn(urdu(text))

    /** Urdu alerts: "روپے" and "روپیہ" read as Rs, and a few Urdu words for sent and received are added in English. */
    private val urduWords = listOf(
        "روپے" to " Rs ", "روپیہ" to " Rs ", "روپئے" to " Rs ",
        "بھیجے" to " sent ", "بھیج دیے" to " sent ", "ادا" to " paid ", "کٹوتی" to " deducted ", "نکالے" to " withdrawn ",
        "موصول" to " received ", "وصول" to " received ", "جمع" to " deposited ",
    )

    private fun urdu(text: String): String {
        if (text.none { it in '\u0600'..'\u06FF' }) return text
        var t = text.map { c -> if (c in '\u06F0'..'\u06F9') '0' + (c - '\u06F0') else if (c in '\u0660'..'\u0669') '0' + (c - '\u0660') else c }
            .joinToString("")
        for ((u, e) in urduWords) t = t.replace(u, e)
        return t
    }

    private val refRe = Regex(
        "\\b(?:tid|trx\\s*id|txn\\s*id|trans(?:action)?\\s*id|ref(?:erence)?(?:\\s*(?:no|number|#))?|rrn|stan)\\b\\.?\\s*[:#-]?\\s*([A-Z0-9]{6,24})\\b",
        opt,
    )

    /** The transaction number an alert gives (TID, reference, RRN), uppercased, or null. Used to tell payments apart. */
    fun reference(text: String): String? =
        refRe.find(text)?.groupValues?.get(1)?.uppercase()?.takeIf { v -> v.any { it.isDigit() } }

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
        val text = withoutFooters(urdu(raw)).replace(Regex("\\s+"), " ")
        val reversed = reversal.containsMatchIn(text)
        if (!reversed && skip.containsMatchIn(text)) return null
        if (softSkip.containsMatchIn(text) && !done.containsMatchIn(text) && !reversed) return null
        val amount = findAmount(text) ?: (if (fromWallet) findBareAmount(text) else null) ?: return null
        if (amount <= 0) return null
        if (reversed) return Parsed(amount, true, merchant(text, true))
        if (toYou.containsMatchIn(text)) return Parsed(amount, true, merchant(text, true).ifBlank { byName(text) })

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

    /** Words that show a message is about money moving in an account, used when the wording isn't one the lists know. */
    private val evidence = Regex(
        "\\b(transaction|txn|trx|tid|ref|rrn|payment|paid|pay|transfer|transferred|sent|received|a/c|acct|account|wallet|" +
            "card|ibft|raast|debit|credit|debited|credited|deducted|withdraw\\w*|deposit\\w*|purchase\\w*|merchant|bill|" +
            "top ?up|load|cash ?out|cash ?in|refund\\w*|successful(?:ly)?|completed)\\b",
        opt
    )

    /**
     * A second, looser reading for the banking apps and SMS senders you use, for wording the lists above don't
     * know. It needs an amount and some sign of money moving, and still skips codes, failures, requests and
     * pending payments. What it finds is never counted as certain: it waits in To confirm, and what you
     * confirm there teaches Hisaab the wording (see [Patterns]).
     */
    fun loose(raw: String): Parsed? {
        val text = withoutFooters(urdu(raw)).replace(Regex("\\s+"), " ")
        if (!reversal.containsMatchIn(text) && skip.containsMatchIn(text)) return null
        if (!evidence.containsMatchIn(text)) return null
        val amount = findAmount(text) ?: findBareAmount(text) ?: findAnyAmount(text) ?: return null
        if (amount <= 0) return null
        val lower = text.lowercase()
        val e = earliest(lower, expenseWords)
        val i = earliest(lower, incomeWords)
        val isIncome = reversal.containsMatchIn(text) || toYou.containsMatchIn(text) ||
            (i != null && (e == null || i <= e))
        return Parsed(amount, isIncome, merchant(text, isIncome), sure = false)
    }

    /** Any money-looking number, like "5,000.00" or "1500.50", when nothing marks it as Rs. Plain whole numbers under 4 digits and IDs are left out. */
    private fun findAnyAmount(text: String): Long? {
        for (m in Regex("(?<![0-9A-Za-z*])([0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]{1,2})?|[0-9]{1,7}\\.[0-9]{2})(?![0-9])").findAll(text)) {
            val before = text.substring(maxOf(0, m.range.first - 24), m.range.first)
            if (balanceBefore.containsMatchIn(before) || idBefore.containsMatchIn(before) || feeBefore.containsMatchIn(before)) continue
            val v = com.hashir.hisaab.data.Money.parse(m.groupValues[1]) ?: continue
            if (v > 0) return v
        }
        return null
    }

    /** Words just before an amount that mean it's a balance or limit, not the payment. Whole words only, so "Iqbal" and "Global" are fine. */
    private val balanceBefore = Regex(
        "\\b(?:bal|balance|avl|avail|available|limit|lmt|closing|outstanding)\\b[^0-9]{0,14}$", opt
    )

    /** Words just before an amount that mean it's a fee or tax on the payment, not the payment itself. */
    private val feeBefore = Regex("\\b(?:fee|fees|charges?|tax|fed|wht|commission)\\b[^0-9]{0,10}$", opt)

    /** Words before a number that make it a reference, account or card number rather than money. */
    private val idBefore = Regex("\\b(?:tid|txn|trx|ref|reference|id|no|number|a/c|acct|account|card|stan|rrn|cnic|mobile|ph)\\b[^0-9]{0,6}$|[*x•]$", opt)

    /**
     * Picks the payment amount. "Rs 500" is trusted over "500 Rs", because a reference number on the line
     * before can sit right next to "Rs" once lines are joined. Balances are skipped, and a fee is only
     * used when nothing else is there.
     */
    private val prefixRe = Regex("\\b(?:rs|pkr)\\.?\\s*:?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)", opt)
    private val suffixRe = Regex("\\b([0-9][0-9,]*(?:\\.[0-9]{1,2})?)\\s*(?:rs|pkr)\\b", opt)

    private fun findAmount(text: String): Long? {
        var fee: Long? = null
        for ((re, prefixed) in listOf(prefixRe to true, suffixRe to false)) {
            for (m in re.findAll(text)) {
                val before = text.substring(maxOf(0, m.range.first - 24), m.range.first)
                if (balanceBefore.containsMatchIn(before)) continue
                if (!prefixed && idBefore.containsMatchIn(before)) continue
                val v = com.hashir.hisaab.data.Money.parse(m.groupValues[1].replace(",", "")) ?: continue
                if (v <= 0) continue
                if (feeBefore.containsMatchIn(before)) { if (fee == null) fee = v; continue }
                return v
            }
        }
        return fee
    }

    private fun findBareAmount(text: String): Long? {
        for (m in bareAmountRe.findAll(text)) {
            val before = text.substring(maxOf(0, m.range.first - 24), m.range.first)
            if (balanceBefore.containsMatchIn(before)) continue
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

    /** The payer in "transferred to you by Ali Khan". */
    private fun byName(text: String): String =
        Regex("\\bby\\s+([A-Za-z][A-Za-z&'\\- ]{1,40})", opt).find(text)?.groupValues?.get(1)
            ?.let { n -> stops.find(" $n")?.let { " $n".substring(0, it.range.first) } ?: n }?.trim()?.take(30).orEmpty()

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
