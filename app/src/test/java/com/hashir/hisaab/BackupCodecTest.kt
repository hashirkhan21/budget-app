package com.hashir.hisaab

import com.hashir.hisaab.data.Account
import com.hashir.hisaab.data.Category
import com.hashir.hisaab.data.CategoryGroup
import com.hashir.hisaab.data.Debt
import com.hashir.hisaab.data.Goal
import com.hashir.hisaab.data.MerchantRule
import com.hashir.hisaab.data.Recurring
import com.hashir.hisaab.data.Reminder
import com.hashir.hisaab.data.TaskItem
import com.hashir.hisaab.data.Txn
import com.hashir.hisaab.data.TxnStatus
import com.hashir.hisaab.data.TxnType
import com.hashir.hisaab.sync.Codec
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** Every record must come back from the Sheet backup exactly as it went in. */
class BackupCodecTest {
    private fun <T> roundTrip(v: T, enc: (T) -> JSONObject, dec: (JSONObject) -> T): T =
        dec(JSONObject(enc(v).toString()))

    @Test fun account() {
        val a = Account(3, "SadaPay", 123450, 2)
        assertEquals(a, roundTrip(a, Codec::account, Codec::readAccount))
    }

    @Test fun groupAndCategory() {
        val g = CategoryGroup(7, "Office", "🏢", 0xFF7986CB, 1)
        assertEquals(g, roundTrip(g, Codec::group, Codec::readGroup))
        val c = Category(12, "Office travel", "🚕", 0xFFE57373, 500000, false, 3, 7)
        assertEquals(c, roundTrip(c, Codec::category, Codec::readCategory))
        val noGroup = c.copy(groupId = null, isIncome = true, budget = 0)
        assertEquals(noGroup, roundTrip(noGroup, Codec::category, Codec::readCategory))
    }

    @Test fun ruleAndRecurring() {
        val r = MerchantRule("foodpanda", 4, 1_700_000_000_000)
        assertEquals(r, roundTrip(r, Codec::rule, Codec::readRule))
        val b = Recurring(2, "Internet", 350050, TxnType.EXPENSE, null, "UBL", 5, 2, true, 202612, 202611, false)
        assertEquals(b, roundTrip(b, Codec::recurring, Codec::readRecurring))
    }

    @Test fun tasksAndReminders() {
        val t = TaskItem(9, "Pay rent", "to landlord", 1_765_000_000_000, true, true, 3, "MONTHLY", false, null, 1_764_000_000_000, null)
        assertEquals(t, roundTrip(t, Codec::task, Codec::readTask))
        val binned = t.copy(done = true, doneAt = 1_765_100_000_000, deletedAt = 1_765_200_000_000, dueAt = null)
        assertEquals(binned, roundTrip(binned, Codec::task, Codec::readTask))
        val r = Reminder(4, "Call home", 1_765_000_000_000, "WEEKLY", false, null)
        assertEquals(r, roundTrip(r, Codec::reminder, Codec::readReminder))
    }

    @Test fun goalsAndDebts() {
        val g = Goal(1, "Laptop", "💻", 25000000, 4000000, null, 1_760_000_000_000, false)
        assertEquals(g, roundTrip(g, Codec::goal, Codec::readGoal))
        val d = Debt(5, "Ali", 1000000, 250000, true, "dinner", 1_766_000_000_000, 1_760_000_000_000, false)
        assertEquals(d, roundTrip(d, Codec::debt, Codec::readDebt))
    }

    @Test fun paymentsComeBackSynced() {
        val t = Txn("abc", 150075, TxnType.TRANSFER, null, "SadaPay", "rent share", "Sara", 1_765_000_000_000,
            TxnStatus.CONFIRMED, "NOTIFICATION", dirty = true, deleted = false, updatedAt = 1_765_000_000_500,
            toAccount = "UBL", deletedAt = null)
        assertEquals(t.copy(dirty = false), roundTrip(t, Codec::txn, Codec::readTxn))
        val binned = t.copy(type = TxnType.EXPENSE, categoryId = 3, toAccount = "", deleted = true, deletedAt = 1_765_100_000_000)
        assertEquals(binned.copy(dirty = true), roundTrip(binned, Codec::txn, Codec::readTxn))
    }

    @Test fun olderBackupsInRupeesComeBackInPaisa() {
        val o = JSONObject("""{"id":"x","amount":1500.75,"type":"EXPENSE","timestamp":1}""")
        assertEquals(150075L, Codec.readTxn(o).amount)
        val c = JSONObject("""{"id":1,"name":"Food","budget":0.1}""")
        assertEquals(10L, Codec.readCategory(c).budget)
    }
}
