package com.hashir.hisaab

import com.hashir.hisaab.data.Budgets
import com.hashir.hisaab.data.Periods
import com.hashir.hisaab.data.Recurring
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class BillsTest {
    private fun at(y: Int, m: Int, d: Int, h: Int = 12): Long =
        Calendar.getInstance().apply { clear(); set(y, m - 1, d, h, 0) }.timeInMillis

    private val rent = Recurring(id = 1, name = "Rent", amount = 5_000_000, dayOfMonth = 1)

    @Test fun newBillAfterItsDayStartsNextMonth() {
        val now = at(2026, 12, 14)
        val saved = Budgets.startingBill(rent.copy(id = 0), now)
        assertEquals(202612, saved.lastAddedMonth)
        assertEquals(emptyList<Long>(), Budgets.duesOwed(saved, now))
    }

    @Test fun newBillBeforeItsDayIsAddedThisMonth() {
        val now = at(2026, 12, 14)
        val saved = Budgets.startingBill(rent.copy(id = 0, dayOfMonth = 20), now)
        assertEquals(0, saved.lastAddedMonth)
        assertEquals(1, Budgets.duesOwed(saved, at(2026, 12, 20, 10)).size)
    }

    @Test fun missedMonthIsCaughtUp() {
        val r = rent.copy(lastAddedMonth = 202610)
        val owed = Budgets.duesOwed(r, at(2026, 12, 14)).map { Periods.yyyymm(it) }
        assertEquals(listOf(202611, 202612), owed)
    }

    @Test fun nothingOwedOnceAdded() =
        assertEquals(emptyList<Long>(), Budgets.duesOwed(rent.copy(lastAddedMonth = 202612), at(2026, 12, 14)))

    @Test fun dayThirtyOneIsTheLastDay() {
        val due = Budgets.dueInMonth(rent.copy(dayOfMonth = 31), at(2026, 11, 5))
        assertEquals(at(2026, 11, 30, 9), due)
    }
}
