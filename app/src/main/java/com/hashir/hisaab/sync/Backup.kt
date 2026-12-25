package com.hashir.hisaab.sync

import androidx.room.withTransaction
import com.hashir.hisaab.data.Account
import com.hashir.hisaab.data.Category
import com.hashir.hisaab.data.CategoryGroup
import com.hashir.hisaab.data.Debt
import com.hashir.hisaab.data.Goal
import com.hashir.hisaab.data.MerchantRule
import com.hashir.hisaab.data.Money
import com.hashir.hisaab.data.Prefs
import com.hashir.hisaab.data.Recurring
import com.hashir.hisaab.data.Reminder
import com.hashir.hisaab.data.Repo
import com.hashir.hisaab.data.TaskItem
import com.hashir.hisaab.data.Txn
import com.hashir.hisaab.reminders.AlarmScheduler
import com.hashir.hisaab.widget.HisaabWidget
import org.json.JSONArray
import org.json.JSONObject

/**
 * A full copy of the app's data, kept in a "Backup" tab of your own Sheet: payments (with the
 * Recycle bin), categories and main categories, budgets, accounts and starting amounts, monthly
 * bills, tasks, reminders, goals, lent and borrowed money, learned payee categories and settings.
 *
 * Not included: the Sheet link and secret word (you enter those to restore), and the detection
 * log, because notification and SMS text stays on the phone.
 */
class Backup(private val repo: Repo) {

    data class Info(val at: Long, val counts: Map<String, Int>)

    /**
     * Sends everything to the Sheet. Returns how many records went, or null when [auto] found nothing
     * changed since the last backup. An automatic backup also won't replace a newer backup that another
     * phone saved; that shows in Settings and waits for you to tap Back up now.
     */
    suspend fun save(auto: Boolean = false): Info? {
        val p = repo.prefs.now
        require(p.sheetUrl.isNotBlank()) { "Add your Sheet link first" }
        val b = repo.db.backup()
        val rows = JSONArray()
        val counts = linkedMapOf<String, Int>()
        fun <T> add(table: String, list: List<T>, enc: (T) -> JSONObject) {
            list.forEach { rows.put(JSONArray().put(table).put(enc(it).toString())) }
            counts[table] = list.size
        }
        add("account", repo.db.accounts().allOnce(), Codec::account)
        add("group", b.groups(), Codec::group)
        add("category", b.categories(), Codec::category)
        add("rule", b.rules(), Codec::rule)
        add("recurring", b.recurring(), Codec::recurring)
        add("task", b.tasks(), Codec::task)
        add("reminder", b.reminders(), Codec::reminder)
        add("goal", b.goals(), Codec::goal)
        add("debt", b.debts(), Codec::debt)
        add("txn", b.txns(), Codec::txn)
        rows.put(JSONArray().put("settings").put(Codec.settings(p).toString()))
        val fingerprint = sha1(rows.toString())
        if (auto && fingerprint == p.lastBackupHash) {
            repo.prefs.edit { putLong("backupCheckedAt", System.currentTimeMillis()) }
            return null
        }
        val device = Device.label(repo.prefs)
        if (auto) {
            val info = try {
                SheetClient.call(p.sheetUrl, JSONObject().put("token", p.sheetToken).put("action", "backupInfo"))
            } catch (e: Exception) {
                // An older script doesn't know this request; it backs up as before.
                if (e.message?.contains("Unknown action", true) == true) null else throw e
            }
            val other = info?.optString("device").orEmpty()
            if (info != null && other.isNotBlank() && Device.idOf(other) != Device.idOf(device) && info.optLong("at") > p.lastBackupAt) {
                throw IllegalStateException(
                    "Your Sheet's backup was saved by another phone (${Device.nameOf(other)}) after this one's last backup, " +
                        "so it wasn't replaced. Tap Back up now if this phone's data should be the backup."
                )
            }
        }
        val at = System.currentTimeMillis()
        SheetClient.call(p.sheetUrl, JSONObject().apply {
            put("token", p.sheetToken)
            put("action", "backup")
            put("at", at)
            put("rows", rows)
            put("device", device)
        })
        repo.prefs.edit { putLong("lastBackupAt", at); putString("backupProblem", ""); putString("lastBackupHash", fingerprint); putLong("backupCheckedAt", at) }
        return Info(at, counts)
    }

    private fun sha1(s: String): String =
        java.security.MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    /** What the Sheet holds, without changing anything in the app. */
    suspend fun fetch(): Fetched {
        val p = repo.prefs.now
        require(p.sheetUrl.isNotBlank()) { "Add your Sheet link first" }
        val reply = SheetClient.call(p.sheetUrl, JSONObject().apply {
            put("token", p.sheetToken)
            put("action", "readBackup")
        })
        val rows = reply.optJSONArray("rows") ?: JSONArray()
        val byTable = linkedMapOf<String, MutableList<JSONObject>>()
        for (i in 0 until rows.length()) {
            val r = rows.optJSONArray(i) ?: continue
            val table = r.optString(0)
            val obj = try { JSONObject(r.optString(1)) } catch (e: Exception) { continue }
            byTable.getOrPut(table) { mutableListOf() }.add(obj)
        }
        return Fetched(reply.optLong("at", 0), byTable)
    }

    class Fetched(val at: Long, val tables: Map<String, List<JSONObject>>) {
        fun count(table: String) = tables[table]?.size ?: 0
        val isEmpty get() = tables.isEmpty()
    }

    /**
     * Replaces what's in the app with the backup. Payments the Sheet has that are newer than the
     * backup are added afterwards from the Transactions tab, so nothing synced since is missed.
     */
    /** [problem] says why payments synced after the backup couldn't be added, or is null when everything came back. */
    data class Restored(val count: Int, val problem: String?)

    suspend fun restore(f: Fetched): Restored {
        require(!f.isEmpty) { "The Sheet has no backup yet" }
        val db = repo.db
        val b = db.backup()
        fun <T> list(table: String, dec: (JSONObject) -> T): List<T> = f.tables[table].orEmpty().map(dec)
        val accounts = list("account", Codec::readAccount)
        val groups = list("group", Codec::readGroup)
        val cats = list("category", Codec::readCategory)
        val rules = list("rule", Codec::readRule)
        val recurring = list("recurring", Codec::readRecurring)
        val tasks = list("task", Codec::readTask)
        val reminders = list("reminder", Codec::readReminder)
        val goals = list("goal", Codec::readGoal)
        val debts = list("debt", Codec::readDebt)
        val txns = list("txn", Codec::readTxn)

        // Everything is read before anything changes, so a bad backup leaves the app as it was.
        val ctx = com.hashir.hisaab.HisaabApp.instance
        val oldTasks = b.tasks()
        val oldReminders = b.reminders()

        db.withTransaction {
            b.clearTxns(); b.clearRules(); b.clearCategories(); b.clearGroups(); b.clearRecurring()
            b.clearTasks(); b.clearReminders(); b.clearGoals(); b.clearDebts()
            b.putGroups(groups); b.putCategories(cats); b.putRules(rules); b.putRecurring(recurring)
            b.putTasks(tasks); b.putReminders(reminders); b.putGoals(goals); b.putDebts(debts)
            b.putTxns(txns)
            // With no accounts in the backup, they're rebuilt from the restored settings below.
            db.accounts().clear()
            db.accounts().insertAll(accounts)
        }
        // The old items' alarms go once the new ones are in; rescheduleAll below sets the restored ones.
        oldTasks.forEach { AlarmScheduler.cancelTask(ctx, it.id) }
        oldReminders.forEach { AlarmScheduler.cancelReminder(ctx, it.id) }
        if (cats.isEmpty()) repo.seedIfEmpty()
        var problem: String? = null
        f.tables["settings"]?.firstOrNull()?.let {
            try { Codec.applySettings(repo.prefs, it) } catch (e: Exception) { problem = "Your settings couldn't be read from the backup, so they stayed as they were." }
        }
        repo.ensureAccounts()
        repo.upgradeDefaults()
        var n = txns.size
        try { n += SyncEngine(repo).restore() } catch (e: Exception) { problem = listOfNotNull(problem, e.message ?: e.javaClass.simpleName).joinToString(" ") }
        repo.rescheduleAll()
        HisaabWidget.refresh(ctx)
        // The app now matches that backup, so it counts as this phone's latest; the next change backs up again.
        repo.prefs.edit {
            putLong("dbSetAsideAt", 0); putLong("resetAt", 0)
            if (f.at > 0) putLong("lastBackupAt", f.at)
            putLong("backupCheckedAt", System.currentTimeMillis()); putString("lastBackupHash", "")
        }
        return Restored(n, problem)
    }
}

/** Turns each kind of record into JSON and back. Field names match the database columns. */
object Codec {
    private fun JSONObject.longOrNull(k: String): Long? = if (isNull(k)) null else optLong(k)
    private fun JSONObject.put0(k: String, v: Any?): JSONObject = if (v == null) this else put(k, v)
    // The backup keeps money in rupees, as older versions wrote it, so any backup can be restored.
    private fun JSONObject.putMoney(k: String, paisa: Long): JSONObject = put(k, Money.toRupees(paisa))
    private fun JSONObject.money(k: String): Long = Money.fromRupees(optDouble(k, 0.0))

    fun account(a: Account) = JSONObject().put("id", a.id).put("name", a.name).putMoney("opening", a.opening).put("sortOrder", a.sortOrder)
    fun readAccount(o: JSONObject) = Account(o.optLong("id"), o.getString("name"), o.money("opening"), o.optInt("sortOrder"))

    fun group(g: CategoryGroup) = JSONObject().put("id", g.id).put("name", g.name).put("emoji", g.emoji)
        .put("color", g.color).put("sortOrder", g.sortOrder)
    fun readGroup(o: JSONObject) = CategoryGroup(o.getLong("id"), o.getString("name"), o.optString("emoji", "🗂️"),
        o.optLong("color", 0xFF7986CB), o.optInt("sortOrder"))

    fun category(c: Category) = JSONObject().put("id", c.id).put("name", c.name).put("emoji", c.emoji).put("color", c.color)
        .putMoney("budget", c.budget).put("isIncome", c.isIncome).put("sortOrder", c.sortOrder).put0("groupId", c.groupId)
    fun readCategory(o: JSONObject) = Category(o.getLong("id"), o.getString("name"), o.optString("emoji", "📦"),
        o.optLong("color", 0xFFB0BEC5), o.money("budget"), o.optBoolean("isIncome"), o.optInt("sortOrder"),
        o.longOrNull("groupId"))

    fun rule(r: MerchantRule) = JSONObject().put("merchant", r.merchant).put("categoryId", r.categoryId).put("updatedAt", r.updatedAt)
    fun readRule(o: JSONObject) = MerchantRule(o.getString("merchant"), o.getLong("categoryId"), o.optLong("updatedAt"))

    fun recurring(r: Recurring) = JSONObject().put("id", r.id).put("name", r.name).putMoney("amount", r.amount).put("type", r.type)
        .put0("categoryId", r.categoryId).put("account", r.account).put("dayOfMonth", r.dayOfMonth)
        .put("remindDaysBefore", r.remindDaysBefore).put("autoAdd", r.autoAdd).put("lastAddedMonth", r.lastAddedMonth)
        .put("lastRemindedMonth", r.lastRemindedMonth).put("active", r.active)
    fun readRecurring(o: JSONObject) = Recurring(o.getLong("id"), o.getString("name"), o.money("amount"),
        o.optString("type", "EXPENSE"), o.longOrNull("categoryId"), o.optString("account", "Cash"), o.optInt("dayOfMonth", 1),
        o.optInt("remindDaysBefore", 1), o.optBoolean("autoAdd"), o.optInt("lastAddedMonth"), o.optInt("lastRemindedMonth"),
        o.optBoolean("active", true))

    fun task(t: TaskItem) = JSONObject().put("id", t.id).put("title", t.title).put("notes", t.notes).put0("dueAt", t.dueAt)
        .put("hasTime", t.hasTime).put("remind", t.remind).put("priority", t.priority).put("repeat", t.repeat)
        .put("done", t.done).put0("doneAt", t.doneAt).put("createdAt", t.createdAt).put0("deletedAt", t.deletedAt)
    fun readTask(o: JSONObject) = TaskItem(o.getLong("id"), o.getString("title"), o.optString("notes"), o.longOrNull("dueAt"),
        o.optBoolean("hasTime"), o.optBoolean("remind"), o.optInt("priority"), o.optString("repeat", "NONE"),
        o.optBoolean("done"), o.longOrNull("doneAt"), o.optLong("createdAt", System.currentTimeMillis()), o.longOrNull("deletedAt"))

    fun reminder(r: Reminder) = JSONObject().put("id", r.id).put("title", r.title).put("at", r.at).put("repeat", r.repeat)
        .put("enabled", r.enabled).put0("deletedAt", r.deletedAt)
    fun readReminder(o: JSONObject) = Reminder(o.getLong("id"), o.getString("title"), o.optLong("at"),
        o.optString("repeat", "NONE"), o.optBoolean("enabled", true), o.longOrNull("deletedAt"))

    fun goal(g: Goal) = JSONObject().put("id", g.id).put("name", g.name).put("emoji", g.emoji).putMoney("target", g.target)
        .putMoney("saved", g.saved).put0("targetDate", g.targetDate).put("createdAt", g.createdAt).put("done", g.done)
    fun readGoal(o: JSONObject) = Goal(o.getLong("id"), o.getString("name"), o.optString("emoji", "🎯"),
        o.money("target"), o.money("saved"), o.longOrNull("targetDate"),
        o.optLong("createdAt", System.currentTimeMillis()), o.optBoolean("done"))

    fun debt(d: Debt) = JSONObject().put("id", d.id).put("person", d.person).putMoney("original", d.original)
        .putMoney("remaining", d.remaining).put("theyOweMe", d.theyOweMe).put("note", d.note).put0("dueAt", d.dueAt)
        .put("createdAt", d.createdAt).put("settled", d.settled)
    fun readDebt(o: JSONObject) = Debt(o.getLong("id"), o.getString("person"), o.money("original"),
        o.money("remaining"), o.optBoolean("theyOweMe"), o.optString("note"), o.longOrNull("dueAt"),
        o.optLong("createdAt", System.currentTimeMillis()), o.optBoolean("settled"))

    fun txn(t: Txn) = JSONObject().put("id", t.id).putMoney("amount", t.amount).put("type", t.type).put0("categoryId", t.categoryId)
        .put("account", t.account).put("note", t.note).put("merchant", t.merchant).put("timestamp", t.timestamp)
        .put("status", t.status).put("source", t.source).put("deleted", t.deleted).put("updatedAt", t.updatedAt)
        .put("toAccount", t.toAccount).put0("deletedAt", t.deletedAt)
    /**
     * Restored payments are already in the Sheet, so they come back as synced. Ones in the Recycle bin
     * are sent again, so the Sheet is sure to have dropped them.
     */
    fun readTxn(o: JSONObject) = Txn(
        id = o.getString("id"), amount = o.money("amount"), type = o.optString("type", "EXPENSE"),
        categoryId = o.longOrNull("categoryId"), account = o.optString("account", "Cash"), note = o.optString("note"),
        merchant = o.optString("merchant"), timestamp = o.optLong("timestamp"), status = o.optString("status", "CONFIRMED"),
        source = o.optString("source", "MANUAL"), dirty = o.optBoolean("deleted"), deleted = o.optBoolean("deleted"),
        updatedAt = o.optLong("updatedAt"), toAccount = o.optString("toAccount"), deletedAt = o.longOrNull("deletedAt"),
    )

    fun settings(p: Prefs.Snapshot) = JSONObject().put("currency", p.currency).put("syncHours", p.syncHours)
        .put("autoAccept", p.autoAccept).put("smsEnabled", p.smsEnabled).put("learnMode", p.learnMode)
        .put("watchedApps", p.watchedApps.entries.joinToString("\n") { "${it.key}=${it.value}" })
        .put("startOfMonthDay", p.startOfMonthDay).put("rollover", p.rollover).put("appLock", p.appLock)
        .put("lastRecap", p.lastRecap).put("autoBackup", p.autoBackup).put("defaultsVersion", p.defaultsVersion)
        .put("emailSources", p.emailSources.entries.joinToString("\n") { "${it.key}=${it.value}" })
        .put("accounts", p.accounts.joinToString("|"))
        .put("smsSenders", p.smsSenders.entries.joinToString("\n") { "${it.key}=${it.value}" })
        .put("readAllApps", p.readAllApps).put("keepReading", p.keepReading)
        .put("openingBalances", p.openingBalances.entries.joinToString("\n") { "${it.key}=${Money.toRupees(it.value)}" })

    fun applySettings(prefs: Prefs, o: JSONObject) = prefs.edit {
        if (o.has("currency")) putString("currency", o.getString("currency"))
        if (o.has("syncHours")) putInt("syncHours", o.getInt("syncHours"))
        if (o.has("autoAccept")) putBoolean("autoAccept", o.getBoolean("autoAccept"))
        if (o.has("smsEnabled")) putBoolean("smsEnabled", o.getBoolean("smsEnabled"))
        if (o.has("learnMode")) putBoolean("learnMode", o.getBoolean("learnMode"))
        if (o.has("watchedApps")) putString("watchedApps", o.getString("watchedApps"))
        if (o.has("startOfMonthDay")) putInt("startOfMonthDay", o.getInt("startOfMonthDay"))
        if (o.has("rollover")) putBoolean("rollover", o.getBoolean("rollover"))
        if (o.has("appLock")) putBoolean("appLock", o.getBoolean("appLock"))
        if (o.has("lastRecap")) putLong("lastRecap", o.getLong("lastRecap"))
        if (o.has("autoBackup")) putBoolean("autoBackup", o.getBoolean("autoBackup"))
        // Older backups have no number, so accounts added since (like JazzCash) are added after restoring.
        putInt("defaultsVersion", o.optInt("defaultsVersion", 0))
        if (o.has("emailSources")) putString("emailSources", o.getString("emailSources"))
        // Sent to the script again on the next sync, in case the Sheet's list differs.
        putString("emailSourcesSent", "")
        if (o.has("accounts")) putString("accounts", o.getString("accounts"))
        if (o.has("smsSenders")) putString("smsSenders", o.getString("smsSenders"))
        if (o.has("readAllApps")) putBoolean("readAllApps", o.getBoolean("readAllApps"))
        if (o.has("keepReading")) putBoolean("keepReading", o.getBoolean("keepReading"))
        if (o.has("openingBalances")) putString("openingBalances", o.getString("openingBalances"))
    }
}
