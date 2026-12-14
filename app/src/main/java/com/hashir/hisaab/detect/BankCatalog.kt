package com.hashir.hisaab.detect

/**
 * Common Pakistani bank and wallet apps, so the app picker can point them out. An app is matched
 * by its package name where it's known, otherwise by its name on the phone, so a new app from the
 * same bank is still found. Any other app can be linked from the full list too.
 */
object BankCatalog {
    data class Bank(val account: String, val packages: List<String> = emptyList(), val words: List<String> = emptyList())

    // Order matters where names overlap: HBL Konnect before HBL.
    val list = listOf(
        Bank("UBL", listOf("app.com.brd"), listOf("ubl")),
        Bank("HBL Konnect", words = listOf("konnect")),
        Bank("HBL", words = listOf("hbl")),
        Bank("Meezan", listOf("invo8.meezan.mb"), listOf("meezan")),
        Bank("MCB", words = listOf("mcb")),
        Bank("Bank Alfalah", listOf("com.base.bankalfalah"), listOf("alfalah", "alfa")),
        Bank("Allied Bank", words = listOf("myabl", "allied bank", "abl")),
        Bank("Askari", listOf("com.askari"), listOf("askari")),
        Bank("Bank Al Habib", words = listOf("bank al habib", "alhabib", "al habib", "bahl")),
        Bank("Habib Metro", words = listOf("habibmetro", "habib metro")),
        Bank("Faysal Bank", words = listOf("faysal")),
        Bank("BankIslami", words = listOf("bankislami", "bank islami")),
        Bank("JS Bank", words = listOf("js bank", "jsbl", "js mobile")),
        Bank("Standard Chartered", words = listOf("standard chartered", "sc mobile")),
        Bank("Soneri Bank", words = listOf("soneri")),
        Bank("Bank of Punjab", words = listOf("bank of punjab", "bop")),
        Bank("NBP", words = listOf("nbp", "national bank")),
        Bank("Dubai Islamic", words = listOf("dubai islamic")),
        Bank("Bank Makramah", words = listOf("makramah")),
        Bank("Silkbank", words = listOf("silkbank")),
        Bank("Mashreq", words = listOf("mashreq")),
        Bank("Easypaisa", listOf("pk.com.telenor.phoenix"), listOf("easypaisa")),
        Bank("JazzCash", listOf("com.techlogix.mobilinkcustomer"), listOf("jazzcash", "jazz cash")),
        Bank("NayaPay", listOf("com.nayapay.app"), listOf("nayapay")),
        Bank("SadaPay", listOf("com.sadapay.app"), listOf("sadapay")),
        Bank("Zindigi", words = listOf("zindigi")),
        Bank("Upaisa", words = listOf("upaisa")),
        Bank("Raqami", words = listOf("raqami")),
    )

    /** The bank this app most likely belongs to, or null when it doesn't look like a banking app. */
    fun match(pkg: String, label: String): Bank? {
        list.firstOrNull { pkg in it.packages }?.let { return it }
        val l = label.lowercase()
        val parts = pkg.lowercase().split('.', '_')
        return list.firstOrNull { b ->
            b.words.any { w ->
                Regex("(?<![a-z])" + Regex.escape(w) + "(?![a-z])").containsMatchIn(l) ||
                    (' ' !in w && parts.any { it == w })
            }
        }
    }

    /** True when an account name appears as a word in this text, like "HBL" in an SMS from HBL. */
    fun mentions(text: String, account: String): Boolean = mentionsAt(text, account).isNotEmpty()

    /** Where an account name appears as a word in this text. */
    fun mentionsAt(text: String, account: String): List<Int> {
        val key = account.lowercase().trim()
        if (key.length < 3 || key == "cash") return emptyList()
        return Regex("(?<![a-z])" + Regex.escape(key) + "(?![a-z])").findAll(text.lowercase()).map { it.range.first }.toList()
    }

    private val toBefore = Regex("\\b(?:to|into|towards|beneficiary|receiver|recipient)\\b[^.]{0,12}$")
    private val ownBefore = Regex("\\b(?:your|from|ur)\\b[^.]{0,12}$")

    /**
     * Which of your accounts a message is about, going by its text. In "transferred from your HBL A/C to
     * SadaPay", HBL is yours and SadaPay is where the money went, so an account named right after "your" or
     * "from" wins, and one named only after "to" is passed over. Null when no account fits.
     */
    fun accountInText(text: String, accounts: List<String>): String? {
        val lower = text.lowercase()
        val hits = accounts.sortedByDescending { it.length }.flatMap { a -> mentionsAt(lower, a).map { a to it } }
        if (hits.isEmpty()) return null
        fun before(at: Int) = lower.substring(maxOf(0, at - 24), at)
        hits.filter { ownBefore.containsMatchIn(before(it.second)) && !toBefore.containsMatchIn(before(it.second)) }
            .minByOrNull { it.second }?.let { return it.first }
        return hits.sortedBy { it.second }.firstOrNull { !toBefore.containsMatchIn(before(it.second)) }?.first
    }
}
