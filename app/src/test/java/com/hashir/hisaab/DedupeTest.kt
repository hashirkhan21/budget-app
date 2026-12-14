package com.hashir.hisaab

import com.hashir.hisaab.data.Dedupe
import com.hashir.hisaab.data.Txn
import com.hashir.hisaab.data.TxnSource
import com.hashir.hisaab.data.TxnType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DedupeTest {
    private val t0 = 1_800_000_000_000L
    private val min = 60_000L
    private fun txn(account: String, source: String, at: Long, type: String = TxnType.EXPENSE, deleted: Boolean = false) =
        Txn(amount = 50000, type = type, account = account, source = source, timestamp = at, deleted = deleted)

    @Test fun twoRealLoadsTenMinutesApartAreKept() = assertFalse(
        Dedupe.isDuplicate(listOf(txn("Easypaisa", TxnSource.NOTIFICATION, t0)), TxnType.EXPENSE, "Easypaisa", TxnSource.NOTIFICATION, t0 + 10 * min)
    )

    @Test fun secondAlertForTheSamePaymentIsMerged() = assertTrue(
        Dedupe.isDuplicate(listOf(txn("NayaPay", TxnSource.NOTIFICATION, t0)), TxnType.EXPENSE, "NayaPay", TxnSource.NOTIFICATION, t0 + 30_000)
    )

    @Test fun smsAndAppCopyAreMergedEvenWithDifferentAccountNames() = assertTrue(
        Dedupe.isDuplicate(listOf(txn("Bank", TxnSource.SMS, t0)), TxnType.EXPENSE, "UBL", TxnSource.NOTIFICATION, t0 + 3 * min)
    )

    @Test fun ublEmailAndAppCopyAreMerged() = assertTrue(
        Dedupe.isDuplicate(listOf(txn("UBL", TxnSource.NOTIFICATION, t0)), TxnType.EXPENSE, "UBL", TxnSource.EMAIL, t0 + 5 * min)
    )

    @Test fun manualEntryOnSameAccountIsMerged() = assertTrue(
        Dedupe.isDuplicate(listOf(txn("SadaPay", TxnSource.MANUAL, t0)), TxnType.EXPENSE, "SadaPay", TxnSource.NOTIFICATION, t0 + 2 * min)
    )

    @Test fun manualEntryOnAnotherAccountIsKept() = assertFalse(
        Dedupe.isDuplicate(listOf(txn("Cash", TxnSource.MANUAL, t0)), TxnType.EXPENSE, "SadaPay", TxnSource.NOTIFICATION, t0 + 2 * min)
    )

    @Test fun moneyInAndMoneyOutAreNeverMerged() = assertFalse(
        Dedupe.isDuplicate(listOf(txn("SadaPay", TxnSource.NOTIFICATION, t0)), TxnType.INCOME, "NayaPay", TxnSource.NOTIFICATION, t0 + min)
    )

    @Test fun deletedOnesDontCount() = assertFalse(
        Dedupe.isDuplicate(listOf(txn("UBL", TxnSource.SMS, t0, deleted = true)), TxnType.EXPENSE, "UBL", TxnSource.NOTIFICATION, t0 + min)
    )

    @Test fun olderThanFifteenMinutesIsKept() = assertFalse(
        Dedupe.isDuplicate(listOf(txn("Bank", TxnSource.SMS, t0)), TxnType.EXPENSE, "UBL", TxnSource.NOTIFICATION, t0 + 16 * min)
    )
}
