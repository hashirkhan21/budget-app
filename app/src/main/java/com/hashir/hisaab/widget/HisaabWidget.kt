package com.hashir.hisaab.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.hashir.hisaab.HisaabApp
import com.hashir.hisaab.MainActivity
import com.hashir.hisaab.R
import com.hashir.hisaab.data.Budgets
import com.hashir.hisaab.data.Money
import com.hashir.hisaab.data.Periods
import com.hashir.hisaab.data.TxnType
import kotlinx.coroutines.launch

/**
 * Home screen widget: this month's spending, what's left, and one-tap add buttons.
 * It only updates when you add or change something, never on a timer, so it costs no battery.
 */
class HisaabWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        val app = context.applicationContext as HisaabApp
        app.appScope.launch {
            try { draw(context, manager, ids) } finally { pending.finish() }
        }
    }

    companion object {
        /** Redraws any widgets on the home screen. Does nothing when none are placed. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, HisaabWidget::class.java))
            if (ids.isEmpty()) return
            context.sendBroadcast(Intent(context, HisaabWidget::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            })
        }

        private suspend fun draw(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val repo = (context.applicationContext as HisaabApp).repo
            val p = repo.prefs.now
            val period = Periods.period(0, p.startOfMonthDay)
            val prev = Periods.period(-1, p.startOfMonthDay)
            val txns = repo.db.txns().confirmedBetweenOnce(period.start, period.end)
            val cats = repo.db.categories().allOnce()
            val spent = txns.filter { it.type == TxnType.EXPENSE }.sumOf { it.amount }
            val carry = Budgets.carry(cats, repo.db.txns().confirmedBetweenOnce(prev.start, prev.end), p.rollover)
            val budget = Budgets.total(cats, carry)
            val left = budget - spent
            val daysLeft = ((period.end - System.currentTimeMillis()) / 86_400_000L).toInt() + 1

            val sub = when {
                budget <= 0 -> "Set budgets in the app to see what's left"
                left >= 0 && daysLeft > 0 -> "${Money.fmt(left, p.currency)} left · ${Money.fmt(left / daysLeft, p.currency)} a day"
                left >= 0 -> "${Money.fmt(left, p.currency)} left"
                else -> "${Money.fmt(-left, p.currency)} over budget"
            }
            val second = p.accounts.firstOrNull { it.equals("SadaPay", true) } ?: p.accounts.getOrNull(1)

            for (id in ids) {
                val v = RemoteViews(context.packageName, R.layout.widget_hisaab)
                // With app lock on, the home screen shows no amounts.
                if (p.appLock) {
                    v.setTextViewText(R.id.w_spent, "${p.currency} ••••")
                    v.setTextViewText(R.id.w_sub, "Open Hisaab to see your budget")
                } else {
                    v.setTextViewText(R.id.w_spent, Money.fmt(spent, p.currency))
                    v.setTextViewText(R.id.w_sub, sub)
                }
                v.setOnClickPendingIntent(R.id.w_root, open(context, null, 0))
                v.setOnClickPendingIntent(R.id.w_add, open(context, MainActivity.ACTION_QUICK_ADD, 1))
                if (second != null) {
                    v.setTextViewText(R.id.w_add2, "+ $second")
                    v.setOnClickPendingIntent(R.id.w_add2, open(context, MainActivity.ACTION_QUICK_ADD, 2, second))
                }
                manager.updateAppWidget(id, v)
            }
        }

        private fun open(context: Context, action: String?, code: Int, account: String? = null): PendingIntent {
            val i = Intent(context, MainActivity::class.java).apply {
                if (action != null) this.action = action
                if (account != null) putExtra("account", account)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            return PendingIntent.getActivity(context, 700 + code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
