package com.hashir.hisaab

import com.hashir.hisaab.data.Periods
import com.hashir.hisaab.data.Repeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class PeriodsTest {
    private fun at(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0): Long =
        Calendar.getInstance().apply { clear(); set(y, m - 1, d, h, min) }.timeInMillis

    @Test fun calendarMonthWhenStartDayIsOne() {
        val p = Periods.period(0, 1, at(2026, 12, 14))
        assertEquals(at(2026, 12, 1, 0), p.start)
        assertEquals(at(2027, 1, 1, 0), p.end)
    }

    @Test fun payDayMonthBeforeTheStartDay() {
        // Budget month starts on the 25th: on 14 Dec you're in 25 Nov to 24 Dec.
        val p = Periods.period(0, 25, at(2026, 12, 14))
        assertEquals(at(2026, 11, 25, 0), p.start)
        assertEquals(at(2026, 12, 25, 0), p.end)
    }

    @Test fun payDayMonthOnTheStartDay() {
        val p = Periods.period(0, 25, at(2026, 12, 25, 0, 1))
        assertEquals(at(2026, 12, 25, 0), p.start)
        assertEquals(at(2027, 1, 25, 0), p.end)
    }

    @Test fun previousPeriodCrossesTheYear() {
        val p = Periods.period(-1, 10, at(2026, 1, 5))
        assertEquals(at(2025, 11, 10, 0), p.start)
        assertEquals(at(2025, 12, 10, 0), p.end)
    }

    @Test fun startDayIsKeptTo28() {
        // A start day of 31 would skip February, so it's treated as 28.
        val p = Periods.period(0, 31, at(2026, 3, 1))
        assertEquals(at(2026, 2, 28, 0), p.start)
        assertEquals(at(2026, 3, 28, 0), p.end)
    }

    @Test fun yearMonthNumber() {
        assertEquals(202612, Periods.yyyymm(at(2026, 12, 14)))
    }

    @Test fun repeatsMoveToTheNextTimeAfterNow() {
        val from = at(2026, 12, 14, 12)
        assertEquals(at(2026, 12, 15, 9), Periods.nextOccurrence(at(2026, 12, 1, 9), Repeat.DAILY, from))
        assertEquals(at(2026, 12, 15, 9), Periods.nextOccurrence(at(2026, 12, 1, 9), Repeat.WEEKLY, from))
        assertEquals(at(2027, 1, 1, 9), Periods.nextOccurrence(at(2026, 12, 1, 9), Repeat.MONTHLY, from))
        assertNull(Periods.nextOccurrence(at(2026, 12, 1, 9), Repeat.NONE, from))
    }
}
