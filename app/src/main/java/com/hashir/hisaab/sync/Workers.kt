package com.hashir.hisaab.sync

import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.hashir.hisaab.HisaabApp
import com.hashir.hisaab.data.Periods
import com.hashir.hisaab.data.Recurring
import com.hashir.hisaab.data.Txn
import com.hashir.hisaab.data.TxnSource
import com.hashir.hisaab.data.TxnStatus
import com.hashir.hisaab.data.Money
import com.hashir.hisaab.reminders.Notifier
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

object Workers {
    private const val SYNC = "sheet-sync"
    private const val SYNC_NOW = "sheet-sync-now"
    private const val DAILY = "daily-bills"

    /**
     * Sync runs every few hours, only with internet and when the battery isn't low.
     * Android batches it with other apps' work, so it costs almost nothing.
     */
    fun schedule(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        val prefs = (ctx.applicationContext as HisaabApp).repo.prefs.now
        // syncHours 0 means only when you tap Sync now.
        if (prefs.sheetUrl.isNotBlank() && prefs.syncHours > 0) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(prefs.syncHours.toLong().coerceAtLeast(1), TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .setRequiresBatteryNotLow(true)
                        .build()
                )
                .build()
            wm.enqueueUniquePeriodicWork(SYNC, ExistingPeriodicWorkPolicy.UPDATE, req)
        } else {
            wm.cancelUniqueWork(SYNC)
        }
        val daily = PeriodicWorkRequestBuilder<DailyWorker>(12, TimeUnit.HOURS).build()
        wm.enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, daily)
    }

    fun syncNow(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(SYNC_NOW, ExistingWorkPolicy.REPLACE, req)
    }
}

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val repo = (applicationContext as HisaabApp).repo
        if (repo.prefs.now.sheetUrl.isBlank()) return Result.success()
        return try {
            val r = SyncEngine(repo).sync()
            val msg = buildString {
                append("Synced. Sent ${r.pushed} change${if (r.pushed == 1) "" else "s"}")
                if (r.imported > 0) append(", ${r.imported} new from email")
            }
            repo.prefs.edit {
                putLong("lastSyncAt", System.currentTimeMillis())
                putString("lastSyncMessage", msg)
            }
            Result.success()
        } catch (e: Exception) {
            repo.prefs.edit { putString("lastSyncMessage", "Last try failed: ${e.message ?: e.javaClass.simpleName}") }
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }
}

/** Twice a day: adds recurring bills that are due and reminds you of ones coming up. */
class DailyWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        RecurringRunner.run(applicationContext)
        val repo = (applicationContext as HisaabApp).repo
        repo.emptyBinOlderThan()
        repo.db.detection().trim(System.currentTimeMillis() - 30L * 24 * 3600 * 1000)
        MonthlyRecap.maybeSend(applicationContext)
        com.hashir.hisaab.detect.ListenerHealth.nudge(applicationContext)
        com.hashir.hisaab.widget.HisaabWidget.refresh(applicationContext)
        return Result.success()
    }
}

/** Once per budget month, a short note on how last month went. */
object MonthlyRecap {
    suspend fun maybeSend(ctx: Context) {
        val repo = (ctx.applicationContext as HisaabApp).repo
        val p = repo.prefs.now
        val cur = Periods.period(0, p.startOfMonthDay)
        if (p.lastRecap >= cur.start) return
        repo.prefs.edit { putLong("lastRecap", cur.start) }
        // Only in the first few days of a month, and never on the first run after installing.
        if (p.lastRecap == 0L || System.currentTimeMillis() - cur.start > 4L * 86_400_000L) return
        val prev = Periods.period(-1, p.startOfMonthDay)
        val txns = repo.db.txns().confirmedBetweenOnce(prev.start, prev.end)
        if (txns.isEmpty()) return
        val cats = repo.db.categories().allOnce()
        val spent = txns.filter { it.type == com.hashir.hisaab.data.TxnType.EXPENSE }.sumOf { it.amount }
        val income = txns.filter { it.type == com.hashir.hisaab.data.TxnType.INCOME }.sumOf { it.amount }
        val top = txns.filter { it.type == com.hashir.hisaab.data.TxnType.EXPENSE }
            .groupBy { it.categoryId }.mapValues { e -> e.value.sumOf { it.amount } }
            .maxByOrNull { it.value }
        val topCat = top?.key?.let { id -> cats.firstOrNull { it.id == id } }
        val before = Periods.period(-2, p.startOfMonthDay)
        val carry = com.hashir.hisaab.data.Budgets.carry(cats, repo.db.txns().confirmedBetweenOnce(before.start, before.end), p.rollover)
        val budget = com.hashir.hisaab.data.Budgets.total(cats, carry)
        val text = buildString {
            append("You spent ${Money.fmt(spent, p.currency)}")
            if (income > 0) append(" and received ${Money.fmt(income, p.currency)}, so you saved ${Money.fmt(income - spent, p.currency)}")
            append(".")
            if (budget > 0) append(if (spent <= budget) " That's within your ${Money.fmt(budget, p.currency)} budget." else " That's ${Money.fmt(spent - budget, p.currency)} over budget.")
            if (topCat != null && top != null) append(" Most went on ${topCat.emoji} ${topCat.name} (${Money.fmt(top.value, p.currency)}).")
        }
        Notifier.recap(ctx, "${prev.label} summary", text)
    }
}

object RecurringRunner {
    /** The app and the background job both run this, so only one run at a time may add bills. */
    private val lock = Mutex()

    suspend fun run(ctx: Context) = lock.withLock { runLocked(ctx) }

    private suspend fun runLocked(ctx: Context) {
        val repo = (ctx.applicationContext as HisaabApp).repo
        val now = System.currentTimeMillis()
        val cur = repo.prefs.now.currency
        val dayFmt = SimpleDateFormat("EEE d MMM", Locale.getDefault())
        val catIds = repo.db.categories().allOnce().map { it.id }.toSet()
        for (r0 in repo.db.recurring().activeOnce()) {
            // A bill whose category was deleted before this was fixed loses the broken link.
            val r = if (r0.categoryId != null && r0.categoryId !in catIds) r0.copy(categoryId = null) else r0
            var item = r

            // Add this month's bill once its due time has passed.
            val due = dueThisMonth(r, now)
            val dueYm = Periods.yyyymm(due)
            if (now >= due && item.lastAddedMonth != dueYm) {
                if (repo.db.txns().recurringAddedAt(r.name, due) == 0) {
                    repo.saveTxn(
                        Txn(
                            amount = r.amount, type = r.type, categoryId = r.categoryId, account = r.account,
                            merchant = r.name, note = "Recurring", timestamp = due,
                            status = if (r.autoAdd) TxnStatus.CONFIRMED else TxnStatus.PENDING,
                            source = TxnSource.RECURRING,
                        )
                    )
                    if (!r.autoAdd) Notifier.bill(ctx, r.id, "${r.name} is due today", "${Money.fmt(r.amount, cur)} is waiting in your inbox to confirm")
                }
                item = item.copy(lastAddedMonth = dueYm, lastRemindedMonth = maxOf(item.lastRemindedMonth, dueYm))
            }

            // Remind before the next due date, even when it falls early next month (a bill due on the 2nd
            // is reminded about on the 30th or 31st).
            val next = if (now < due) due else dueNextMonth(r, now)
            val nextYm = Periods.yyyymm(next)
            val remindFrom = next - r.remindDaysBefore * 24L * 3600 * 1000
            if (r.remindDaysBefore > 0 && now >= remindFrom && now < next && item.lastRemindedMonth != nextYm) {
                Notifier.bill(ctx, r.id, "${r.name} is due ${dayFmt.format(next)}", Money.fmt(r.amount, cur))
                item = item.copy(lastRemindedMonth = nextYm)
            }
            if (item != r0) repo.db.recurring().upsert(item)
        }
    }

    fun dueNextMonth(r: Recurring, now: Long): Long {
        val c = Calendar.getInstance().apply { timeInMillis = now; set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, 1) }
        return dueThisMonth(r, c.timeInMillis)
    }

    fun dueThisMonth(r: Recurring, now: Long): Long {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val max = c.getActualMaximum(Calendar.DAY_OF_MONTH)
        c.set(Calendar.DAY_OF_MONTH, r.dayOfMonth.coerceIn(1, max))
        c.set(Calendar.HOUR_OF_DAY, 9)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }
}
