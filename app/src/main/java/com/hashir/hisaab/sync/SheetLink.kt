package com.hashir.hisaab.sync

/**
 * Pulls the web app link out of whatever was pasted into the link box.
 * Copying a whole chat message on a phone also copies the words around the link,
 * and Google answers a link with extra words on the end with HTTP 404.
 */
object SheetLink {
    private val SCRIPT = Regex("""https://script\.google\.com/[^\s"'<>]*?/exec\b""")
    private val ANY = Regex("""https?://[^\s"'<>]+""")

    fun clean(raw: String): String {
        val text = raw.trim()
        SCRIPT.find(text)?.let { return it.value }
        ANY.find(text)?.let { return it.value.trimEnd('.', ',', ')', ']') }
        return text
    }
}
