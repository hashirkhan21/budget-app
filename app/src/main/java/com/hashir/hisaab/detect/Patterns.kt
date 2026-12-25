package com.hashir.hisaab.detect

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * What Hisaab has learned from your own corrections. When you confirm or fix a payment that was read
 * from an alert, the alert's wording (without the amount, numbers and payee) is remembered for that app
 * or SMS sender, with what it really was. The next alert worded the same way is then read that way and
 * counted as certain, even when the built-in word lists don't know the wording.
 * Kept only on the phone, in its own small file. No message text is stored, only its common words.
 */
object Patterns {
    const val INCOME = "INCOME"
    const val EXPENSE = "EXPENSE"
    /** "Not a payment": alerts worded like this are noted in What was read but never added. */
    const val IGNORE = "IGNORE"

    private const val MAX = 400
    private const val MATCH = 0.6
    private const val SAME = 0.9

    data class Pattern(val sender: String, val kind: String, val words: Set<String>)

    @Volatile private var cache: MutableList<Pattern>? = null

    private fun file(ctx: Context) = ctx.getSharedPreferences("patterns", Context.MODE_PRIVATE)

    private fun load(ctx: Context): MutableList<Pattern> {
        cache?.let { return it }
        val list = mutableListOf<Pattern>()
        try {
            val arr = JSONArray(file(ctx).getString("list", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val w = o.getJSONArray("w")
                list.add(Pattern(o.getString("s"), o.getString("k"), (0 until w.length()).map { w.getString(it) }.toSet()))
            }
        } catch (_: Exception) { }
        cache = list
        return list
    }

    private fun save(ctx: Context, list: List<Pattern>) {
        val arr = JSONArray()
        list.forEach { p -> arr.put(JSONObject().put("s", p.sender).put("k", p.kind).put("w", JSONArray(p.words.toList()))) }
        file(ctx).edit().putString("list", arr.toString()).apply()
    }

    /** The app or SMS sender a pattern belongs to, so one bank's wording can't decide another's. */
    fun senderKey(sender: String) = sender.lowercase().filter { it.isLetterOrDigit() || it == '.' }

    private val noise = setOf(
        "the", "and", "for", "you", "your", "with", "has", "have", "been", "was", "are", "from", "this", "that",
        "pkr", "rs", "on", "at", "of", "to", "is", "in", "via", "dear", "customer", "thank", "thanks",
    )

    /** The wording of an alert: its words, without amounts, numbers, the payee's name and filler. */
    fun words(text: String, merchant: String = ""): Set<String> {
        val skip = merchant.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }.toSet()
        return text.lowercase()
            .split(Regex("[^\\p{L}]+"))
            .filter { it.length >= 2 && it !in noise && it !in skip }
            .toSet()
    }

    private fun similarity(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val inter = a.count { it in b }
        return inter.toDouble() / (a.size + b.size - inter)
    }

    /** What alerts worded like [text] from [sender] turned out to be, or null if nothing similar was learned. */
    fun match(ctx: Context, sender: String, text: String, merchant: String = ""): String? {
        val key = senderKey(sender)
        val w = words(text, merchant)
        return load(ctx).asSequence()
            .filter { it.sender == key }
            .map { it to similarity(it.words, w) }
            .filter { it.second >= MATCH }
            .maxByOrNull { it.second }?.first?.kind
    }

    /** Remembers that alerts worded like [text] from [sender] are [kind]. A newer lesson replaces a near-identical older one. */
    @Synchronized
    fun learn(ctx: Context, sender: String, text: String, merchant: String, kind: String) {
        val key = senderKey(sender)
        val w = words(text, merchant)
        if (key.isEmpty() || w.size < 2) return
        val list = load(ctx)
        list.removeAll { it.sender == key && similarity(it.words, w) >= SAME }
        list.add(0, Pattern(key, kind, w))
        while (list.size > MAX) list.removeAt(list.size - 1)
        save(ctx, list)
    }

    fun count(ctx: Context) = load(ctx).size

    @Synchronized
    fun clear(ctx: Context) {
        cache = mutableListOf()
        file(ctx).edit().remove("list").apply()
    }
}
