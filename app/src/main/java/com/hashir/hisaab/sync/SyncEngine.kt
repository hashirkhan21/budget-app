package com.hashir.hisaab.sync

import com.hashir.hisaab.data.DetectionEntry
import com.hashir.hisaab.data.Money
import com.hashir.hisaab.data.Repo
import com.hashir.hisaab.data.Txn
import com.hashir.hisaab.data.TxnSource
import com.hashir.hisaab.data.TxnStatus
import com.hashir.hisaab.data.TxnType
import com.hashir.hisaab.detect.TxnParser
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The app is the main copy of your money data. Each sync sends what changed (new, edited and
 * deleted transactions) to the Sheet, and brings back anything the script found in your
 * Gmail (UBL alert emails), which lands in the app's inbox for you to confirm.
 */
class SyncEngine(private val repo: Repo) {

    companion object {
        /** Payments per request to the Sheet. */
        const val CHUNK = 300
    }

    data class Result(val pushed: Int, val imported: Int, val unread: Int = 0) {
        /** What to show after a sync. */
        fun message(): String = "Synced. Sent $pushed change${if (pushed == 1) "" else "s"}" +
            (if (imported > 0) ", $imported new from email" else "") +
            (if (unread > 0) ". $unread email${if (unread == 1) "" else "s"} couldn't be read, see Detection > What was read" else "")
    }

    suspend fun sync(): Result {
        val p = repo.prefs.now
        require(p.sheetUrl.isNotBlank()) { "Add your Sheet link in Settings first" }
        val cats = repo.db.categories().allOnce().associateBy { it.id }
        val groups = repo.db.groups().allOnce().associateBy { it.id }

        val dirty = repo.db.txns().dirty().filter { it.deleted || it.status == TxnStatus.CONFIRMED }
        val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        fun enc(t: Txn) = JSONObject().apply {
            put("id", t.id)
            put("date", dateFmt.format(Date(t.timestamp)))
            put("timestamp", t.timestamp)
            put("type", t.type)
            put("amount", Money.toRupees(t.amount))
            put("category", t.categoryId?.let { cats[it]?.name } ?: "")
            put("account", t.account)
            put("merchant", t.merchant)
            put("note", t.note)
            put("source", t.source)
            put("deleted", t.deleted)
            put("updatedAt", t.updatedAt)
            put("toAccount", t.toAccount)
            put("group", t.categoryId?.let { cats[it]?.groupId }?.let { groups[it]?.name } ?: "")
        }
        // Sent in parts, each marked as sent once the Sheet has it, so a big change (renaming an account
        // touches every payment) can't time out as one request and then be retried from the start forever.
        var reply = JSONObject()
        val parts = if (dirty.isEmpty()) listOf(emptyList()) else dirty.chunked(CHUNK)
        for (part in parts) {
            reply = SheetClient.call(p.sheetUrl, JSONObject().apply {
                put("token", p.sheetToken)
                put("action", "sync")
                put("transactions", JSONArray().apply { part.forEach { put(enc(it)) } })
                // The Summary tab's "this month" starts on the same day as the app's budget month.
                put("startDay", p.startOfMonthDay)
            })
            part.forEach { repo.db.txns().markClean(it.id, it.updatedAt) }
        }
        repo.emptyBinOlderThan()

        // Things the script found in Gmail.
        val inbox = reply.optJSONArray("inbox") ?: JSONArray()
        val ackIds = JSONArray()
        var imported = 0
        var unread = 0
        for (i in 0 until inbox.length()) {
            val o = inbox.getJSONObject(i)
            val id = o.optString("id")
            if (id.isBlank()) continue
            // The app reads the email text with the same rules as notifications and SMS, so the Sheet
            // and the app can't disagree. Rows from an older script that couldn't be read that way
            // still carry the script's own amount.
            val raw = o.optString("raw")
            val parsed = TxnParser.parse(raw)
            val oldAmount = Money.fromRupees(o.optDouble("amount", 0.0))
            if (parsed != null || oldAmount > 0) {
                val t = repo.addDetected(
                    amount = parsed?.amount ?: oldAmount,
                    isIncome = parsed?.isIncome ?: (o.optString("type") == TxnType.INCOME),
                    merchant = parsed?.merchant ?: o.optString("merchant"),
                    account = o.optString("account").ifBlank { "UBL" },
                    source = TxnSource.EMAIL,
                    at = o.optLong("timestamp", System.currentTimeMillis()),
                    rawText = raw,
                    id = id,
                )
                if (t != null) imported++
                logEmail(id, o, raw, parsed?.amount ?: oldAmount,
                    if (parsed?.isIncome ?: (o.optString("type") == TxnType.INCOME)) TxnType.INCOME else TxnType.EXPENSE, t?.id)
            } else if (logEmail(id, o, raw, null, null, null)) {
                // Kept instead of dropped, so it shows in What was read and can be added by hand.
                unread++
            }
            ackIds.put(id)
        }
        if (ackIds.length() > 0) {
            SheetClient.call(p.sheetUrl, JSONObject().apply {
                put("token", p.sheetToken)
                put("action", "ack")
                put("ids", ackIds)
            })
        }
        sendEmailSources()
        autoBackup()
        return Result(dirty.size, imported, unread)
    }

    /**
     * Records a bank email in What was read, like notifications and SMS, so it can be checked, added by hand,
     * and matched by its transaction number. Returns false when it was already recorded.
     */
    private suspend fun logEmail(id: String, o: JSONObject, raw: String, amount: Long?, type: String?, txnId: String?): Boolean {
        if (repo.db.detection().seen("email|$id", 0L) > 0) return false
        repo.db.detection().insert(
            DetectionEntry(
                source = TxnSource.EMAIL, sender = o.optString("account").ifBlank { "Email" }, text = raw,
                at = o.optLong("timestamp", System.currentTimeMillis()), hash = "email|$id",
                parsedAmount = amount, parsedType = type, txnId = txnId,
            )
        )
        return true
    }

    /**
     * Tells the Sheet's script which banks' alert emails to read, after you change the list in the app.
     * An older script doesn't know this request; that shows in Settings and doesn't stop the sync.
     */
    private fun sendEmailSources() {
        val p = repo.prefs.now
        val list = p.emailSources.entries.joinToString("\n") { "${it.key}=${it.value}" }
        if (list == p.emailSourcesSent) return
        try {
            SheetClient.call(p.sheetUrl, JSONObject().apply {
                put("token", p.sheetToken)
                put("action", "emailSources")
                put("sources", JSONArray().apply {
                    p.emailSources.forEach { (sender, account) -> put(JSONObject().put("sender", sender).put("account", account)) }
                })
            })
            repo.prefs.edit { putString("emailSourcesSent", list); putString("emailProblem", "") }
        } catch (e: Exception) {
            repo.prefs.edit { putString("emailProblem", e.message ?: e.javaClass.simpleName) }
        }
    }

    /**
     * After each sync, when anything changed, everything else is copied to the Sheet's Backup tab too. A problem
     * here (such as an older script in the Sheet) doesn't stop the sync; it shows in Settings.
     */
    private suspend fun autoBackup() {
        val p = repo.prefs.now
        if (!p.autoBackup) return
        // After Start from scratch, or when the app had to start empty, the Sheet holds the only full copy.
        // Don't replace it on its own; Back up now (or Restore) makes that choice.
        if (maxOf(p.resetAt, p.dbSetAsideAt) > p.lastBackupAt) return
        // After every sync, but only when something changed since the last backup, so a restore brings
        // back what you had at the last sync instead of up to a day earlier.
        try {
            Backup(repo).save(auto = true)
        } catch (e: Exception) {
            repo.prefs.edit { putString("backupProblem", e.message ?: e.javaClass.simpleName) }
        }
    }

    /** Brings every transaction back from the Sheet, for a new phone or a reinstall. */
    suspend fun restore(): Int {
        val p = repo.prefs.now
        val reply = SheetClient.call(p.sheetUrl, JSONObject().apply {
            put("token", p.sheetToken)
            put("action", "restore")
        })
        val cats = repo.db.categories().allOnce()
        val arr = reply.optJSONArray("transactions") ?: JSONArray()
        var n = 0
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val id = o.optString("id")
            if (id.isBlank()) continue
            if (repo.db.txns().get(id) != null) continue
            val catName = o.optString("category")
            val type = when (o.optString("type")) {
                TxnType.INCOME -> TxnType.INCOME
                TxnType.TRANSFER -> TxnType.TRANSFER
                else -> TxnType.EXPENSE
            }
            val amount = Money.fromRupees(o.optDouble("amount", 0.0))
            val at = o.optLong("timestamp", System.currentTimeMillis())
            val account = o.optString("account", "Cash")
            val source = o.optString("source", TxnSource.MANUAL)
            val merchant = o.optString("merchant")
            // A payment this phone already picked up again from a notification since the reinstall isn't added twice.
            val near = repo.db.txns().findSimilarAll(amount, at - com.hashir.hisaab.data.Dedupe.WINDOW, at + com.hashir.hisaab.data.Dedupe.WINDOW)
            if (com.hashir.hisaab.data.Dedupe.isDuplicate(near, emptyMap(),
                    com.hashir.hisaab.data.Dedupe.Incoming(type, account, source, at, merchant))) continue
            // A category renamed since is matched by the payee's usual category instead of being left empty.
            val catId = if (type == TxnType.TRANSFER) null
                else cats.firstOrNull { it.name.equals(catName, true) && it.isIncome == (type == TxnType.INCOME) }?.id
                    ?: repo.learnedCategory(merchant, type == TxnType.INCOME)
            val t = Txn(
                id = id,
                amount = amount,
                type = type,
                categoryId = catId,
                toAccount = o.optString("toAccount"),
                account = account,
                merchant = merchant,
                note = o.optString("note"),
                timestamp = at,
                source = source,
                dirty = false,
            )
            repo.db.txns().insertIgnore(t)
            n++
        }
        return n
    }
}
