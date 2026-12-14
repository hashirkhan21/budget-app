package com.hashir.hisaab

import com.hashir.hisaab.data.Calc
import com.hashir.hisaab.data.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {
    @Test fun readsTypedAmounts() {
        assertEquals(25000L, Money.parse("250"))
        assertEquals(25050L, Money.parse("250.5"))
        assertEquals(125050L, Money.parse("1,250.50"))
        assertEquals(1L, Money.parse("0.005"))
        assertEquals(-50000L, Money.parse("-500"))
        assertNull(Money.parse("abc"))
        assertNull(Money.parse(""))
    }

    @Test fun showsAmounts() {
        assertEquals("Rs 1,250", Money.fmt(125000, "Rs"))
        assertEquals("Rs 1,250.05", Money.fmt(125005, "Rs"))
        assertEquals("-Rs 40", Money.fmt(-4000, "Rs"))
        assertEquals("250.50", Money.plain(25050))
        assertEquals("-3", Money.plain(-300))
    }

    @Test fun smallAmountsAddUpExactly() {
        // Ten payments of Rs 0.10 make exactly Rs 1, which decimals in a Double don't.
        val total = List(10) { Money.parse("0.10")!! }.sum()
        assertEquals(100L, total)
        assertEquals("1", Money.plain(total))
    }

    @Test fun rupeesRoundTrip() {
        assertEquals(150075L, Money.fromRupees(1500.75))
        assertEquals(1500.75, Money.toRupees(150075), 0.0)
        assertEquals(1L, Money.fromRupees(0.01))
    }

    @Test fun calculatorGivesPaisa() {
        assertEquals(57000L, Calc.eval("450+120"))
        assertEquals(40000L, Calc.eval("1200/3"))
        assertEquals(75000L, Calc.eval("3x250"))
        assertEquals(70000L, Calc.eval("100+200×3"))
        assertEquals(33333L, Calc.eval("1000/3"))
        assertEquals(30L, Calc.eval("0.1+0.2"))
        assertNull(Calc.eval("5/0"))
        assertNull(Calc.eval("abc"))
    }
}
