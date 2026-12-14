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
    fun mentions(text: String, account: String): Boolean {
        val key = account.lowercase().trim()
        if (key.length < 3 || key == "cash") return false
        return Regex("(?<![a-z])" + Regex.escape(key) + "(?![a-z])").containsMatchIn(text.lowercase())
    }
}
