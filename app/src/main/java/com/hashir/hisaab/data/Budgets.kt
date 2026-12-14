package com.hashir.hisaab.data

import java.util.Calendar

/** Small money helpers shared by the screens, the widget and the background jobs. */
object Budgets {

    /**
     * With rollover on, each budgeted category gets last month's leftover added (or its overspend
     * taken off). Only one month is carried, so an old bad month doesn't follow you forever.
     */
    fun carry(cats: List<Category>, prevTxns: List<Txn>, rollover: Boolean): Map<Long, Long> {
        if (!rollover) return emptyMap()
        val spentPrev = prevTxns.filter { it.type == TxnType.EXPENSE }
            .groupBy { it.categoryId }.mapValues { e -> e.value.sumOf { it.amount } }
        return cats.filter { !it.isIncome && it.budget > 0 }
            .associate { it.id to (it.budget - (spentPrev[it.id] ?: 0L)) }
    }

    /** The month's total spending budget, with any rollover added, as Home, the widget, Reports and the summary all show it. */
    fun total(cats: List<Category>, carry: Map<Long, Long>): Long =
        cats.filter { !it.isIncome && it.budget > 0 }.sumOf { (it.budget + (carry[it.id] ?: 0L)).coerceAtLeast(0L) }

    /** Current balance of each account: its starting amount plus everything confirmed since. */
    fun balances(accounts: List<String>, opening: Map<String, Long>, net: List<NameTotal>, transfersIn: List<NameTotal>): List<Pair<String, Long>> {
        val n = net.associate { it.name to it.total }
        val t = transfersIn.associate { it.name to it.total }
        val names = (accounts + n.keys + t.keys).distinct()
        return names.map { a -> a to (opening[a] ?: 0L) + (n[a] ?: 0L) + (t[a] ?: 0L) }
            .filter { (a, v) -> a in accounts || v != 0L }
    }

    /** The next due date of a recurring bill from [now], at 9 AM. */
    fun nextDue(r: Recurring, now: Long = System.currentTimeMillis()): Long {
        val ym = Periods.yyyymm(now)
        val c = Calendar.getInstance().apply { timeInMillis = now }
        fun dueIn(cal: Calendar): Long {
            val x = cal.clone() as Calendar
            x.set(Calendar.DAY_OF_MONTH, r.dayOfMonth.coerceIn(1, x.getActualMaximum(Calendar.DAY_OF_MONTH)))
            x.set(Calendar.HOUR_OF_DAY, 9); x.set(Calendar.MINUTE, 0); x.set(Calendar.SECOND, 0); x.set(Calendar.MILLISECOND, 0)
            return x.timeInMillis
        }
        val thisMonth = dueIn(c)
        if (r.lastAddedMonth != ym && thisMonth >= Periods.startOfToday()) return thisMonth
        c.set(Calendar.DAY_OF_MONTH, 1)
        c.add(Calendar.MONTH, 1)
        return dueIn(c)
    }

    /** A bill's due time, 9 AM on its day, in the month that [anyTimeInMonth] falls in (day 31 becomes the last day). */
    fun dueInMonth(r: Recurring, anyTimeInMonth: Long): Long {
        val x = Calendar.getInstance().apply { timeInMillis = anyTimeInMonth }
        x.set(Calendar.DAY_OF_MONTH, r.dayOfMonth.coerceIn(1, x.getActualMaximum(Calendar.DAY_OF_MONTH)))
        x.set(Calendar.HOUR_OF_DAY, 9); x.set(Calendar.MINUTE, 0); x.set(Calendar.SECOND, 0); x.set(Calendar.MILLISECOND, 0)
        return x.timeInMillis
    }

    /**
     * The due times a bill is owed for at [now]: this month's once it's due, and any of the two months
     * before that were missed (the phone was off, say). A bill never added before (month 0) only gets this month's.
     */
    fun duesOwed(r: Recurring, now: Long): List<Long> = (2 downTo 0).mapNotNull { back ->
        val m = Calendar.getInstance().apply { timeInMillis = now; set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, -back) }
        val due = dueInMonth(r, m.timeInMillis)
        val ym = Periods.yyyymm(due)
        due.takeIf { it <= now && ym > r.lastAddedMonth && (r.lastAddedMonth != 0 || back == 0) }
    }

    /** A new bill whose day has already passed this month starts next month, so it doesn't repeat one you already paid. */
    fun startingBill(r: Recurring, now: Long): Recurring =
        if (r.id == 0L && r.lastAddedMonth == 0 && now >= dueInMonth(r, now)) r.copy(lastAddedMonth = Periods.yyyymm(now)) else r
}

/**
 * Lets the amount box work as a calculator: "450+120", "1200/3", "3x250".
 * Multiplication and division go before addition and subtraction. Returns paisa, or null if it can't be read.
 */
object Calc {
    fun hasOperator(s: String) = s.any { it in "+-−*x×/÷" } && s.trim().length > 1

    fun eval(input: String): Long? {
        val s = input.replace(",", "").replace(" ", "")
            .replace('−', '-').replace('×', '*').replace('x', '*').replace('X', '*').replace('÷', '/')
            .trimEnd('+', '-', '*', '/')
        if (s.isEmpty()) return null
        val nums = mutableListOf<Double>()
        val ops = mutableListOf<Char>()
        var i = 0
        while (i < s.length) {
            val start = i
            if (s[i] == '-' && (i == 0)) i++
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            nums += s.substring(start, i).toDoubleOrNull() ?: return null
            if (i < s.length) {
                val op = s[i]
                if (op !in "+-*/") return null
                ops += op
                i++
            }
        }
        if (nums.size != ops.size + 1) return null
        // First pass: * and /
        val n2 = mutableListOf(nums[0])
        val o2 = mutableListOf<Char>()
        for (k in ops.indices) {
            when (ops[k]) {
                '*' -> n2[n2.lastIndex] = n2.last() * nums[k + 1]
                '/' -> { if (nums[k + 1] == 0.0) return null; n2[n2.lastIndex] = n2.last() / nums[k + 1] }
                else -> { o2 += ops[k]; n2 += nums[k + 1] }
            }
        }
        var total = n2[0]
        for (k in o2.indices) total = if (o2[k] == '+') total + n2[k + 1] else total - n2[k + 1]
        return Math.round(total * 100)
    }

}
