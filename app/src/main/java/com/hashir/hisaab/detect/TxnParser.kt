package com.hashir.hisaab.detect

/**
 * Reads a payment notification, SMS or email and pulls out the amount, whether money went
 * out or came in, and who it was with. It works on wording, not on one app's exact format,
 * so it handles most Pakistani bank and wallet alerts. To fix a message it gets wrong, add
 * words to the lists below, or try the message in Settings > Detection > Test a message.
 */
object TxnParser {
    data class Parsed(val amount: Double, val isIncome: Boolean, val merchant: String)

    private val opt = setOf(RegexOption.IGNORE_CASE)

    /** Messages that mention money but aren't a completed payment. */
    private val skip = Regex(
        "\\b(otp|one[- ]?time|verification code|passcode|do not share|never share|log ?in|sign ?in|" +
            "failed|unsuccessful|declined|insufficient|request(?:ed)? (?:money|payment)|requesting|" +
            "offer|avail|win|chance|discount|promo|cashback upto|limited time|due date|bill is due|reminder)\\b",
        opt
    )

    private val amountRe = Regex(
        "\\b(?:rs|pkr)\\.?\\s*:?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)|([0-9][0-9,]*(?:\\.[0-9]{1,2})?)\\s*(?:rs|pkr)\\b",
        opt
    )

    private val expenseWords = listOf(
        "sent", "paid", "debited", "debit of", "transferred", "transfer of", "transfer to", "withdrawn",
        "withdrawal", "purchase", "purchased", "spent", "payment of", "payment to", "made a payment",
        "deducted", "charged", "bill paid", "bill payment", "mobile load", "easyload", "top-up", "topup",
        "top up", "from your", "you have paid", "pos txn", "atm",
    )

    private val incomeWords = listOf(
        "received", "credited", "credit of", "deposited", "deposit of", "added to your", "refund",
        "refunded", "cashback", "sent you", "has sent", "transferred to your", "sent to your",
        "you got", "incoming", "salary", "into your",
    )

    fun looksLikeMoney(text: String) = amountRe.containsMatchIn(text)

    fun parse(raw: String): Parsed? {
        val text = raw.replace('\n', ' ').replace(Regex("\\s+"), " ")
        if (skip.containsMatchIn(text)) return null
        val amount = findAmount(text) ?: return null
        if (amount <= 0) return null

        val lower = text.lowercase()
            .replace("credit card", "creditcard")
            .replace("debit card", "debitcard")
        val e = earliest(lower, expenseWords)
        val i = earliest(lower, incomeWords)
        val isIncome = when {
            e == null && i == null -> return null
            e == null -> true
            i == null -> false
            else -> i <= e
        }
        return Parsed(amount, isIncome, merchant(text, isIncome))
    }

    private fun findAmount(text: String): Double? {
        for (m in amountRe.findAll(text)) {
            val before = text.substring(maxOf(0, m.range.first - 22), m.range.first).lowercase()
            if ("bal" in before || "limit" in before || "available" in before || "avl" in before) continue
            val num = (m.groups[1]?.value ?: m.groups[2]?.value ?: continue).replace(",", "")
            return num.toDoubleOrNull() ?: continue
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
