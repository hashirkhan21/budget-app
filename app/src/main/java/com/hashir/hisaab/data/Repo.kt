package com.hashir.hisaab.data

import android.content.Context
import com.hashir.hisaab.reminders.AlarmScheduler
import com.hashir.hisaab.reminders.Notifier
import com.hashir.hisaab.widget.HisaabWidget
import kotlinx.coroutines.flow.first

class Repo(val db: AppDb, val prefs: Prefs, private val context: Context) {

    suspend fun seedIfEmpty() {
        if (db.categories().count() == 0) db.categories().insertAll(DefaultCategories.list())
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
        HisaabWidget.refresh(context)
    }

    suspend fun deleteTxn(t: Txn) {
        db.txns().upsert(t.copy(deleted = true, dirty = true, updatedAt = System.currentTimeMillis()))
        HisaabWidget.refresh(context)
    }

    private fun payeeKey(merchant: String) = merchant.trim().lowercase()

    /** Remembers the category you chose for a payee, so the next payment to them is sorted for you. */
    private suspend fun learn(t: Txn) {
        val key = payeeKey(t.merchant)
        val cat = t.categoryId ?: return
        if (key.isEmpty() || t.type == TxnType.TRANSFER) return
        db.rules().upsert(MerchantRule(key, cat))
    }

    /** The category you last used for this payee, if it still exists and fits income or spending. */
    suspend fun learnedCategory(merchant: String, isIncome: Boolean): Long? {
        val key = payeeKey(merchant)
        if (key.isEmpty()) return null
        val rule = db.rules().get(key) ?: return null
        val cat = db.categories().allOnce().firstOrNull { it.id == rule.categoryId } ?: return null
        return if (cat.isIncome == isIncome) cat.id else null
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
        val carried = Budgets.carry(cats, db.txns().confirmedBetweenOnce(prev.start, prev.end), prefs.now.rollover)[catId] ?: 0.0
        val cat = cat0.copy(budget = (cat0.budget + carried).coerceAtLeast(0.0))
        if (cat.budget <= 0) return
        val spent = db.txns().confirmedBetweenOnce(p.start, p.end)
            .filter { it.type == TxnType.EXPENSE && it.categoryId == catId }
            .sumOf { it.amount }
        val previous = spent - t.amount +
            (if (before != null && before.status == TxnStatus.CONFIRMED && !before.deleted &&
                before.categoryId == catId && before.type == TxnType.EXPENSE) before.amount else 0.0)
        val cur = prefs.now.currency
        when {
            previous < cat.budget && spent >= cat.budget ->
                Notifier.budgetAlert(context, catId, "${cat.emoji} ${cat.name} is over budget",
                    "You've spent ${Money.fmt(spent, cur)} of ${Money.fmt(cat.budget, cur)} this month.")
            previous < cat.budget * 0.8 && spent >= cat.budget * 0.8 ->
                Notifier.budgetAlert(context, catId, "${cat.emoji} ${cat.name} is at ${(spent * 100 / cat.budget).toInt()}%",
                    "${Money.fmt(cat.budget - spent, cur)} left of ${Money.fmt(cat.budget, cur)} this month.")
        }
    }

    /**
     * Adds a transaction found in a notification, SMS or email. Returns the new transaction,
     * or null when it looks like one that's already in the app.
     */
    suspend fun addDetected(
        amount: Double, isIncome: Boolean, merchant: String, account: String,
        source: String, at: Long, rawText: String, id: String? = null,
        forcePending: Boolean = false,
    ): Txn? {
        if (id != null && db.txns().get(id) != null) return null
        if (isDuplicate(amount, if (isIncome) TxnType.INCOME else TxnType.EXPENSE, account, source, at)) return null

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

    /**
     * The same payment often arrives twice: as an SMS and as the app's notification, or as an alert and a
     * receipt from the same app a moment apart. Two real payments of the same amount are kept.
     * - Another channel (SMS, notification, email, a manual entry) within 15 minutes: the same payment.
     *   A manual entry or a bill only counts when it's on the same account.
     * - The same channel and account within 2 minutes: the same payment's second alert.
     */
    private suspend fun isDuplicate(amount: Double, type: String, account: String, source: String, at: Long): Boolean {
        val wide = 15 * 60 * 1000L
        val near = 2 * 60 * 1000L
        val detected = setOf(TxnSource.SMS, TxnSource.NOTIFICATION, TxnSource.EMAIL)
        return db.txns().findSimilarAll(amount, at - wide, at + wide).any { c ->
            if (c.type != type) return@any false
            if (c.source == source) {
                c.account == account && kotlin.math.abs(c.timestamp - at) <= near
            } else {
                c.account == account || (c.source in detected && source in detected)
            }
        }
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

    suspend fun deleteTask(t: TaskItem) {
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

    suspend fun deleteReminder(r: Reminder) {
        AlarmScheduler.cancelReminder(context, r.id)
        db.reminders().delete(r)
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

object Money {
    fun fmt(v: Double, currency: String): String {
        val abs = kotlin.math.abs(v)
        val s = if (abs % 1.0 == 0.0) String.format(java.util.Locale.US, "%,.0f", abs)
        else String.format(java.util.Locale.US, "%,.2f", abs)
        return (if (v < 0) "-" else "") + currency + " " + s
    }

    fun parse(s: String): Double? = s.replace(",", "").trim().toDoubleOrNull()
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
        val t = text.lowercase()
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
