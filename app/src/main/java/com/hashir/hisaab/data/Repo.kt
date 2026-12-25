package com.hashir.hisaab.data

import android.content.Context
import com.hashir.hisaab.detect.BankCatalog
import com.hashir.hisaab.detect.Patterns
import com.hashir.hisaab.detect.TxnParser
import com.hashir.hisaab.reminders.AlarmScheduler
import com.hashir.hisaab.reminders.Notifier
import com.hashir.hisaab.widget.HisaabWidget
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock

class Repo(val db: AppDb, val prefs: Prefs, private val context: Context) {

    suspend fun seedIfEmpty() {
        if (db.categories().count() == 0) db.categories().insertAll(DefaultCategories.list())
    }

    // ---------- Accounts ----------

    /**
     * Accounts live in the database. Older versions kept them only in settings, so the first start
     * after updating copies them across, with their starting amounts.
     */
    suspend fun ensureAccounts() {
        val dao = db.accounts()
        if (dao.count() == 0) {
            val p = prefs.now
            dao.insertAll(p.accounts.mapIndexed { i, a -> Account(name = a, opening = p.openingBalances[a] ?: 0L, sortOrder = i) })
        }
        accountsToPrefs()
    }

    /**
     * Adds accounts and banking apps that later versions built in, once. JazzCash came in version 1.
     * A backup from before then sets the number back, so restoring it adds JazzCash again.
     */
    suspend fun upgradeDefaults() {
        if (prefs.now.defaultsVersion >= 1) return
        val apps = prefs.now.watchedApps
        if (!apps.containsKey(Prefs.JAZZCASH_APP)) prefs.setWatchedApps(apps + (Prefs.JAZZCASH_APP to "JazzCash"))
        if (db.accounts().allOnce().none { it.name.equals("JazzCash", true) }) addAccount("JazzCash")
        prefs.edit { putInt("defaultsVersion", 1) }
    }

    private suspend fun accountsToPrefs() {
        val list = db.accounts().allOnce()
        if (list.isEmpty()) return
        prefs.setAccountsAndOpening(list.map { it.name }, list.associate { it.name to it.opening })
        HisaabWidget.refresh(context)
    }

    private suspend fun writeAccounts(list: List<Account>) {
        db.withTransaction {
            db.accounts().clear()
            db.accounts().insertAll(list.mapIndexed { i, a -> a.copy(id = 0, sortOrder = i) })
        }
        accountsToPrefs()
    }

    suspend fun addAccount(name: String) {
        val n = name.trim().replace("|", "").replace("=", "")
        val list = db.accounts().allOnce()
        if (n.isEmpty() || list.any { it.name.equals(n, true) }) return
        writeAccounts(list + Account(name = n))
    }

    /**
     * Takes the account off your list. Its past payments keep its name. Returns why it can't be removed,
     * or null once it's gone. An account that still holds money, or that a monthly bill still uses, stays,
     * so removing it never changes your total or leaves a bill posting to an account you can't see.
     */
    suspend fun removeAccount(name: String): String? {
        val list = db.accounts().allOnce()
        if (list.size <= 1) return "You need at least one account."
        val a = list.firstOrNull { it.name == name } ?: return null
        val net = db.txns().netByAccountOnce().firstOrNull { it.name == name }?.total ?: 0L
        val tin = db.txns().transfersInOnce().firstOrNull { it.name == name }?.total ?: 0L
        val balance = a.opening + net + tin
        if (balance != 0L) return "$name still holds ${Money.fmt(balance, prefs.now.currency)}. " +
            "Move that money to another account, or set its balance to 0, so your total stays right. Or rename it instead."
        val bills = db.recurring().activeOnce().filter { it.account == name }
        if (bills.isNotEmpty()) return "${bills.joinToString { it.name }} still ${if (bills.size == 1) "uses" else "use"} $name. " +
            "Move ${if (bills.size == 1) "that bill" else "those bills"} to another account first."
        writeAccounts(list.filter { it.name != name })
        val sources = prefs.now.emailSources
        if (sources.values.any { it == name }) prefs.setEmailSources(sources.filterValues { it != name })
        // Apps and SMS senders tied to it stop pointing at an account you can't see.
        val apps = prefs.now.watchedApps
        if (apps.values.any { it == name }) prefs.setWatchedApps(apps.filterValues { it != name })
        val senders = prefs.now.smsSenders
        if (senders.values.any { it == name }) prefs.setSmsSenders(senders.filterValues { it != name })
        return null
    }

    suspend fun makeDefaultAccount(name: String) {
        val list = db.accounts().allOnce()
        val a = list.firstOrNull { it.name == name } ?: return
        writeAccounts(listOf(a) + list.filter { it.name != name })
    }

    suspend fun setOpening(name: String, amount: Long) {
        writeAccounts(db.accounts().allOnce().map { if (it.name == name) it.copy(opening = amount) else it })
    }

    /**
     * Renames an account everywhere: its payments and transfers (which then sync to the Sheet with
     * the new name), monthly bills, and the banking app linked to it for detection.
     * Returns false when the new name is empty or already used.
     */
    suspend fun renameAccount(old: String, newName: String): Boolean {
        val n = newName.trim().replace("|", "").replace("=", "")
        val list = db.accounts().allOnce()
        if (n.isEmpty() || n == old) return false
        if (list.any { it.name.equals(n, true) && !it.name.equals(old, true) }) return false
        val now = System.currentTimeMillis()
        db.withTransaction {
            db.accounts().renameInTxns(old, n, now)
            db.accounts().renameInTransfers(old, n, now)
            db.accounts().renameInRecurring(old, n)
            db.accounts().clear()
            db.accounts().insertAll(list.mapIndexed { i, a -> a.copy(id = 0, sortOrder = i, name = if (a.name == old) n else a.name) })
        }
        val apps = prefs.now.watchedApps
        if (apps.values.any { it == old }) prefs.setWatchedApps(apps.mapValues { if (it.value == old) n else it.value })
        // Email payments name the account too, so they follow the new name instead of splitting the balance.
        val sources = prefs.now.emailSources
        if (sources.values.any { it == old }) prefs.setEmailSources(sources.mapValues { if (it.value == old) n else it.value })
        val senders = prefs.now.smsSenders
        if (senders.values.any { it == old }) prefs.setSmsSenders(senders.mapValues { if (it.value == old) n else it.value })
        accountsToPrefs()
        return true
    }

    // ---------- Money ----------

    suspend fun saveTxn(input: Txn) {
        val t = if (input.type == TxnType.TRANSFER) input.copy(categoryId = null)
        else input.copy(toAccount = "")
        val before = db.txns().get(t.id)
        val now = System.currentTimeMillis()
        db.txns().upsert(t.copy(dirty = true, updatedAt = now))
        if (t.status == TxnStatus.CONFIRMED && t.type == TxnType.EXPENSE) {
            checkBudget(t, before)
        }
        if (t.status == TxnStatus.CONFIRMED) learn(t)
        // Confirming or fixing a payment read from an alert teaches Hisaab how that wording reads.
        if (before != null && t.status == TxnStatus.CONFIRMED && t.type != TxnType.TRANSFER &&
            (t.source == TxnSource.NOTIFICATION || t.source == TxnSource.SMS) &&
            (before.status == TxnStatus.PENDING || before.type != t.type)
        ) {
            db.detection().byTxn(t.id)?.let { e -> Patterns.learn(context, e.sender, e.text, t.merchant, t.type) }
        }
        HisaabWidget.refresh(context)
    }

    /** Removes a payment read from an alert that wasn't one, and remembers that wording, so it isn't added again. */
    suspend fun notAPayment(t: Txn) {
        db.detection().byTxn(t.id)?.let { e -> Patterns.learn(context, e.sender, e.text, t.merchant, Patterns.IGNORE) }
        deleteTxn(t)
    }

    /** Moves a payment to the Recycle bin. It stops counting everywhere and leaves the Sheet at the next sync. */
    suspend fun deleteTxn(t: Txn) {
        val now = System.currentTimeMillis()
        db.txns().upsert(t.copy(deleted = true, deletedAt = now, dirty = true, updatedAt = now))
        HisaabWidget.refresh(context)
    }

    /** Brings a payment back from the Recycle bin. The next sync puts it back in the Sheet. */
    suspend fun restoreTxn(t: Txn) {
        db.txns().upsert(t.copy(deleted = false, deletedAt = null, dirty = true, updatedAt = System.currentTimeMillis()))
        HisaabWidget.refresh(context)
    }

    /** Deletes for good. If the Sheet hasn't heard about the deletion yet, the row waits for the next sync. */
    suspend fun deleteTxnForever(t: Txn) {
        if (t.dirty) db.txns().upsert(t.copy(deleted = true, deletedAt = 0)) else db.txns().hardDelete(t.id)
    }

    private fun payeeKey(merchant: String) = merchant.trim().lowercase()

    /** Remembers the category you chose for a payee, so the next payment to them is sorted for you. */
    private suspend fun learn(t: Txn) {
        val key = payeeKey(t.merchant)
        val cat = t.categoryId ?: return
        if (key.isEmpty() || t.type == TxnType.TRANSFER) return
        db.rules().upsert(MerchantRule(key, cat))
    }

    /**
     * The category of the latest payment with the same name, so a new one to the same payee gets it
     * too. Falls back to the category last picked for that payee when no such payment is left.
     */
    suspend fun learnedCategory(merchant: String, isIncome: Boolean): Long? {
        val key = payeeKey(merchant)
        if (key.isEmpty()) return null
        val cats = db.categories().allOnce()
        fun fits(id: Long?) = id != null && cats.any { it.id == id && it.isIncome == isIncome }
        val latest = db.txns().latestCategoryFor(key, if (isIncome) TxnType.INCOME else TxnType.EXPENSE)
        if (fits(latest)) return latest
        val rule = db.rules().get(key) ?: return null
        return if (fits(rule.categoryId)) rule.categoryId else null
    }

    suspend fun confirm(t: Txn) = saveTxn(t.copy(status = TxnStatus.CONFIRMED))

    suspend fun confirmAll() {
        db.txns().pending().first().forEach { confirm(it) }
    }

    /** Warns once when a category passes 80% and again at 100% of its monthly budget. */
    private suspend fun checkBudget(t: Txn, before: Txn?) {
        val catId = t.categoryId ?: return
        val cats = db.categories().allOnce()
        val cat0 = cats.firstOrNull { it.id == catId } ?: return
        if (cat0.budget <= 0) return
        val p = Periods.period(0, prefs.now.startOfMonthDay)
        if (t.timestamp !in p.start until p.end) return
        val prev = Periods.period(-1, prefs.now.startOfMonthDay)
        val carried = Budgets.carry(cats, db.txns().confirmedBetweenOnce(prev.start, prev.end), prefs.now.rollover)[catId] ?: 0L
        val cat = cat0.copy(budget = (cat0.budget + carried).coerceAtLeast(0L))
        if (cat.budget <= 0) return
        val spent = db.txns().confirmedBetweenOnce(p.start, p.end)
            .filter { it.type == TxnType.EXPENSE && it.categoryId == catId }
            .sumOf { it.amount }
        val previous = spent - t.amount +
            (if (before != null && before.status == TxnStatus.CONFIRMED && !before.deleted &&
                before.categoryId == catId && before.type == TxnType.EXPENSE) before.amount else 0L)
        val cur = prefs.now.currency
        when {
            previous < cat.budget && spent >= cat.budget ->
                Notifier.budgetAlert(context, catId, "${cat.emoji} ${cat.name} is over budget",
                    "You've spent ${Money.fmt(spent, cur)} of ${Money.fmt(cat.budget, cur)} this month.")
            previous * 5 < cat.budget * 4 && spent * 5 >= cat.budget * 4 ->
                Notifier.budgetAlert(context, catId, "${cat.emoji} ${cat.name} is at ${spent * 100 / cat.budget}%",
                    "${Money.fmt(cat.budget - spent, cur)} left of ${Money.fmt(cat.budget, cur)} this month.")
        }
    }

    /**
     * Adds a transaction found in a notification, SMS or email. Returns the new transaction,
     * or null when it looks like one that's already in the app.
     */
    suspend fun addDetected(
        amount: Long, isIncome: Boolean, merchant: String, account: String,
        source: String, at: Long, rawText: String, id: String? = null,
        forcePending: Boolean = false,
    ): Txn? = detectLock.withLock {
        addDetectedLocked(amount, isIncome, merchant, account, source, at, rawText, id, forcePending)
    }

    /** One detected payment at a time, so an SMS, a notification and an email for the same payment can't all pass the duplicate check together. */
    private val detectLock = kotlinx.coroutines.sync.Mutex()

    private suspend fun addDetectedLocked(
        amount: Long, isIncome: Boolean, merchant: String, account: String,
        source: String, at: Long, rawText: String, id: String?, forcePending: Boolean,
    ): Txn? {
        if (id != null && db.txns().get(id) != null) return null
        val type = if (isIncome) TxnType.INCOME else TxnType.EXPENSE
        val near = db.txns().findSimilarAll(amount, at - Dedupe.WINDOW, at + Dedupe.WINDOW)
        val texts = if (near.isEmpty()) emptyMap() else db.detection().textsFor(near.map { it.id }).associate { it.txnId to it.text }
        val incoming = Dedupe.Incoming(type, account, source, at, merchant, TxnParser.reference(rawText))
        if (Dedupe.isDuplicate(near, texts.mapValues { TxnParser.reference(it.value) }, incoming)) return null
        // The other half of a move between two of your own accounts: one transfer, not spending plus income.
        Dedupe.transferPartner(near, texts, incoming, rawText, BankCatalog::mentions)?.let { other ->
            val from = if (other.type == TxnType.EXPENSE) other.account else account
            val to = if (other.type == TxnType.EXPENSE) account else other.account
            saveTxn(other.copy(type = TxnType.TRANSFER, account = from, toAccount = to, categoryId = null,
                merchant = "", status = TxnStatus.PENDING, dirty = true, updatedAt = System.currentTimeMillis()))
            Notifier.detected(context, db.txns().get(other.id) ?: other, prefs.now.currency)
            return null
        }

        val cats = db.categories().allOnce()
        val catName = CategoryGuess.guess(merchant + " " + rawText, isIncome)
        val catId = learnedCategory(merchant, isIncome) ?: cats.firstOrNull { it.name.equals(catName, true) && it.isIncome == isIncome }?.id
            ?: cats.firstOrNull { it.isIncome == isIncome && (it.name == "Other" || it.name == "Other income") }?.id
        val auto = prefs.now.autoAccept && !forcePending
        val t = Txn(
            id = id ?: java.util.UUID.randomUUID().toString(),
            amount = amount,
            type = if (isIncome) TxnType.INCOME else TxnType.EXPENSE,
            categoryId = catId,
            account = account,
            merchant = merchant,
            timestamp = at,
            status = if (auto) TxnStatus.CONFIRMED else TxnStatus.PENDING,
            source = source,
        )
        saveTxn(t)
        if (!auto) Notifier.detected(context, t, prefs.now.currency)
        return t
    }


    // ---------- Tasks ----------

    suspend fun addTask(t: TaskItem): Long {
        val id = db.tasks().insert(t)
        AlarmScheduler.scheduleTask(context, t.copy(id = id))
        return id
    }

    suspend fun updateTask(t: TaskItem) {
        db.tasks().update(t)
        AlarmScheduler.scheduleTask(context, t)
    }

    /** Ticking a repeating task moves it to its next date instead of finishing it. */
    suspend fun toggleTask(t: TaskItem) {
        if (!t.done && t.repeat != Repeat.NONE && t.dueAt != null) {
            val next = Periods.nextOccurrence(t.dueAt, t.repeat, maxOf(System.currentTimeMillis(), t.dueAt)) ?: t.dueAt
            updateTask(t.copy(dueAt = next))
        } else {
            updateTask(t.copy(done = !t.done, doneAt = if (!t.done) System.currentTimeMillis() else null))
        }
    }

    /** Moves a task to the Recycle bin and cancels its reminder. */
    suspend fun deleteTask(t: TaskItem) {
        AlarmScheduler.cancelTask(context, t.id)
        db.tasks().update(t.copy(deletedAt = System.currentTimeMillis()))
    }

    suspend fun restoreTask(t: TaskItem) {
        val back = t.copy(deletedAt = null)
        db.tasks().update(back)
        AlarmScheduler.scheduleTask(context, back)
    }

    suspend fun deleteTaskForever(t: TaskItem) {
        AlarmScheduler.cancelTask(context, t.id)
        db.tasks().delete(t)
    }

    // ---------- Reminders ----------

    suspend fun addReminder(r: Reminder): Long {
        val id = db.reminders().insert(r)
        AlarmScheduler.scheduleReminder(context, r.copy(id = id))
        return id
    }

    suspend fun updateReminder(r: Reminder) {
        db.reminders().update(r)
        AlarmScheduler.scheduleReminder(context, r)
    }

    /** Moves a reminder to the Recycle bin and cancels its alarm. */
    suspend fun deleteReminder(r: Reminder) {
        AlarmScheduler.cancelReminder(context, r.id)
        db.reminders().update(r.copy(deletedAt = System.currentTimeMillis()))
    }

    suspend fun restoreReminder(r: Reminder) {
        val back = r.copy(deletedAt = null)
        db.reminders().update(back)
        AlarmScheduler.scheduleReminder(context, back)
    }

    suspend fun deleteReminderForever(r: Reminder) {
        AlarmScheduler.cancelReminder(context, r.id)
        db.reminders().delete(r)
    }

    // ---------- Recycle bin ----------

    /** Items stay in the Recycle bin for this long, then go for good. */
    val binDays = 30

    suspend fun emptyBinOlderThan(days: Int = binDays) {
        val before = System.currentTimeMillis() - days * 86_400_000L
        db.tasks().purge(before)
        db.reminders().purge(before)
        db.txns().purgeDeleted(before)
    }

    suspend fun emptyBin() {
        db.tasks().binned().first().forEach { deleteTaskForever(it) }
        db.reminders().binned().first().forEach { deleteReminderForever(it) }
        db.txns().binned().first().forEach { deleteTxnForever(it) }
    }

    /**
     * Start from scratch: deletes payments (with the Recycle bin), tasks, reminders, goals and lent or
     * borrowed money on this phone. Settings, accounts, categories with their budgets, monthly bills and
     * learned payee categories stay. The Sheet isn't touched, and automatic backup waits until you
     * tap Back up now, so the backup there stays as it was.
     */
    suspend fun resetData() {
        val b = db.backup()
        b.tasks().forEach { AlarmScheduler.cancelTask(context, it.id) }
        b.reminders().forEach { AlarmScheduler.cancelReminder(context, it.id) }
        db.withTransaction {
            b.clearTxns(); b.clearTasks(); b.clearReminders(); b.clearGoals(); b.clearDebts()
            // Hidden, not deleted, so messages already read aren't added again as new payments.
            db.detection().hideAll()
        }
        prefs.edit { putLong("resetAt", System.currentTimeMillis()) }
        HisaabWidget.refresh(context)
    }

    suspend fun rescheduleAll() {
        db.reminders().enabledOnce().forEach { r ->
            var item = r
            if (r.at < System.currentTimeMillis() && r.repeat != Repeat.NONE) {
                val next = Periods.nextOccurrence(r.at, r.repeat)
                if (next != null) {
                    item = r.copy(at = next)
                    db.reminders().update(item)
                }
            }
            AlarmScheduler.scheduleReminder(context, item)
        }
        db.tasks().withReminders().forEach { AlarmScheduler.scheduleTask(context, it) }
    }
}

/**
 * Money is kept in paisa (Rs 250.50 is 25050), so totals add up exactly.
 * The Sheet, backups and the screens still show rupees.
 */
object Money {
    fun fromRupees(r: Double): Long = Math.round(r * 100).coerceIn(-MAX, MAX)
    fun toRupees(paisa: Long): Double = paisa / 100.0

    fun fmt(paisa: Long, currency: String): String {
        val abs = kotlin.math.abs(paisa)
        val whole = String.format(java.util.Locale.US, "%,d", abs / 100)
        val frac = abs % 100
        val s = if (frac == 0L) whole else whole + "." + frac.toString().padStart(2, '0')
        return (if (paisa < 0) "-" else "") + (if (currency.isEmpty()) s else "$currency $s")
    }

    /** The largest amount accepted, Rs 10 billion. Far bigger would make totals overflow and crash the app. */
    const val MAX = 1_000_000_000_000L

    /** Reads "1,250.5" as 125050 paisa. Returns null if it isn't a number or is over [MAX]. */
    fun parse(s: String): Long? = try {
        java.math.BigDecimal(s.replace(",", "").trim()).movePointRight(2)
            .setScale(0, java.math.RoundingMode.HALF_UP).longValueExact().takeIf { kotlin.math.abs(it) <= MAX }
    } catch (_: Exception) { null }

    /** The amount as you'd type it: "250" or "250.50". */
    fun plain(paisa: Long): String {
        val abs = kotlin.math.abs(paisa)
        val s = if (abs % 100 == 0L) (abs / 100).toString() else (abs / 100).toString() + "." + (abs % 100).toString().padStart(2, '0')
        return if (paisa < 0) "-$s" else s
    }
}

/** Picks a likely category from words in the merchant name or message. */
object CategoryGuess {
    private val rules = listOf(
        "Food" to listOf("foodpanda", "kfc", "mcdonald", "pizza", "burger", "cafe", "restaurant", "hardee", "subway", "dominos", "chai", "bakery", "biryani"),
        "Groceries" to listOf("grocery", "mart", "imtiaz", "carrefour", "metro", "al-fatah", "alfatah", "chase up", "naheed", "pandamart", "greenvalley"),
        "Transport" to listOf("careem", "uber", "indrive", "indriver", "bykea", "yango", "fuel", "petrol", "pso", "shell", "total parco", "attock", "motorway", "m-tag", "mtag"),
        "Bills" to listOf("k-electric", "kelectric", "lesco", "iesco", "fesco", "mepco", "pesco", "gepco", "sngpl", "ssgc", "water", "electricity", "gas bill", "bill payment"),
        "Mobile & Internet" to listOf("jazz", "zong", "telenor", "ufone", "onic", "mobile load", "top up", "topup", "easyload", "ptcl", "nayatel", "stormfiber", "storm fiber", "wateen", "internet"),
        "Shopping" to listOf("daraz", "amazon", "aliexpress", "temu", "khaadi", "outfitters", "sapphire", "store", "shop"),
        "Health" to listOf("pharmacy", "medical", "hospital", "clinic", "dawaai", "sehat", "lab"),
        "Education" to listOf("school", "university", "college", "academy", "course", "udemy", "coursera"),
        "Entertainment" to listOf("netflix", "spotify", "youtube", "steam", "cinema", "cinepax", "playstation", "tapmad"),
    )

    fun guess(text: String, isIncome: Boolean): String {
        // Wallet and bank names aren't what the money was for ("JazzCash" isn't a Jazz top-up).
        val t = text.lowercase().replace("jazzcash", " ").replace("jazz cash", " ")
            .replace("telenor microfinance", " ").replace("telenor bank", " ")
        if (isIncome) {
            return when {
                "salary" in t -> "Salary"
                else -> "Received"
            }
        }
        for ((cat, words) in rules) if (words.any { it in t }) return cat
        if (Regex("\\b(sent|transferred|transfer)\\b").containsMatchIn(t)) return "Transfers"
        return "Other"
    }
}
