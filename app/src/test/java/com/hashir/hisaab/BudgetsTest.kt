package com.hashir.hisaab

import com.hashir.hisaab.data.Budgets
import com.hashir.hisaab.data.Category
import com.hashir.hisaab.data.NameTotal
import com.hashir.hisaab.data.Txn
import com.hashir.hisaab.data.TxnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetsTest {
    private val food = Category(id = 1, name = "Food", emoji = "", color = 0, budget = 2000000)
    private val fuel = Category(id = 2, name = "Fuel", emoji = "", color = 0, budget = 1000000)
    private val fun_ = Category(id = 3, name = "Fun", emoji = "", color = 0)
    private val salary = Category(id = 4, name = "Salary", emoji = "", color = 0, budget = 9999, isIncome = true)
    private val cats = listOf(food, fuel, fun_, salary)

    private fun spend(cat: Long, paisa: Long, type: String = TxnType.EXPENSE) = Txn(amount = paisa, categoryId = cat, type = type)

    @Test fun totalCountsOnlySpendingBudgets() {
        assertEquals(3000000L, Budgets.total(cats, emptyMap()))
    }

    @Test fun rolloverOffCarriesNothing() {
        assertTrue(Budgets.carry(cats, listOf(spend(1, 500000)), rollover = false).isEmpty())
    }

    @Test fun rolloverCarriesLeftoverAndOverspend() {
        val prev = listOf(spend(1, 1500000), spend(2, 1200000), spend(1, 999999, TxnType.INCOME))
        val carry = Budgets.carry(cats, prev, rollover = true)
        assertEquals(500000L, carry[1L])      // Rs 5,000 left on food
        assertEquals(-200000L, carry[2L])     // Rs 2,000 over on fuel
        assertEquals(null, carry[3L])         // no budget, nothing carried
        assertEquals(null, carry[4L])         // income isn't a budget
        // Food 25,000 and fuel 8,000.
        assertEquals(3300000L, Budgets.total(cats, carry))
    }

    @Test fun aBigOverspendNeverMakesABudgetNegative() {
        val carry = Budgets.carry(cats, listOf(spend(1, 2000000), spend(2, 5000000)), rollover = true)
        // Food used all of its budget, and fuel would be -30,000, so it counts as 0 and the total is just food.
        assertEquals(2000000L, Budgets.total(cats, carry))
    }

    @Test fun balancesAddOpeningNetAndTransfersIn() {
        val b = Budgets.balances(
            accounts = listOf("Cash", "Meezan"),
            opening = mapOf("Cash" to 100000L, "Meezan" to 5000000L),
            net = listOf(NameTotal("Cash", -25050), NameTotal("Meezan", -1000000), NameTotal("Old", 0)),
            transfersIn = listOf(NameTotal("Cash", 1000000)),
        ).toMap()
        assertEquals(1074950L, b["Cash"])
        assertEquals(4000000L, b["Meezan"])
        assertEquals(null, b["Old"])  // removed account with nothing left isn't shown
    }

    @Test fun balancesKeepARemovedAccountThatStillHasMoney() {
        val b = Budgets.balances(listOf("Cash"), emptyMap(), listOf(NameTotal("Old", 500)), emptyList()).toMap()
        assertEquals(500L, b["Old"])
    }
}
