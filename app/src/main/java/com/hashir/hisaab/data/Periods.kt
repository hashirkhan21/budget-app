package com.hashir.hisaab.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** A budget month. When the start day isn't 1 (say you get paid on the 25th), a month runs from that day to the day before it next month. */
data class Period(val start: Long, val end: Long, val label: String)

object Periods {
    fun period(offset: Int, startDay: Int, now: Long = System.currentTimeMillis()): Period {
        val day = startDay.coerceIn(1, 28)
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        if (cal.get(Calendar.DAY_OF_MONTH) < day) cal.add(Calendar.MONTH, -1)
        cal.set(Calendar.DAY_OF_MONTH, day)
        startOfDay(cal)
        cal.add(Calendar.MONTH, offset)
        val start = cal.timeInMillis
        val labelCal = cal.clone() as Calendar
        cal.add(Calendar.MONTH, 1)
        val end = cal.timeInMillis
        val fmt = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
        var label = fmt.format(labelCal.time)
        if (day != 1) {
            val d = SimpleDateFormat("d MMM", Locale.getDefault())
            label = d.format(labelCal.time) + " to " + d.format(end - 1)
        }
        return Period(start, end, label)
    }

    fun startOfDay(cal: Calendar) {
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
    }

    fun startOfToday(): Long = Calendar.getInstance().apply { startOfDay(this) }.timeInMillis

    fun yyyymm(millis: Long = System.currentTimeMillis()): Int {
        val c = Calendar.getInstance().apply { timeInMillis = millis }
        return c.get(Calendar.YEAR) * 100 + (c.get(Calendar.MONTH) + 1)
    }

    /** The next time a repeating item fires after [from], moving forward from [at]. */
    fun nextOccurrence(at: Long, repeat: String, from: Long = System.currentTimeMillis()): Long? {
        if (repeat == Repeat.NONE) return null
        val c = Calendar.getInstance().apply { timeInMillis = at }
        var guard = 0
        while (c.timeInMillis <= from && guard < 5000) {
            when (repeat) {
                Repeat.DAILY -> c.add(Calendar.DAY_OF_MONTH, 1)
                Repeat.WEEKLY -> c.add(Calendar.WEEK_OF_YEAR, 1)
                Repeat.MONTHLY -> c.add(Calendar.MONTH, 1)
                else -> return null
            }
            guard++
        }
        return c.timeInMillis
    }
}

/** "Dec" style label for a month start, used under charts. */
fun Periods.shortLabel(millis: Long): String =
    java.text.SimpleDateFormat("MMM", java.util.Locale.getDefault()).format(java.util.Date(millis))
