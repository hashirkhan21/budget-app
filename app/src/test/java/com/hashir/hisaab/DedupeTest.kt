package com.hashir.hisaab

import com.hashir.hisaab.data.Dedupe
import com.hashir.hisaab.data.Dedupe.Incoming
import com.hashir.hisaab.data.Txn
import com.hashir.hisaab.data.TxnSource
import com.hashir.hisaab.data.TxnType
import com.hashir.hisaab.detect.BankCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DedupeTest {
    private val t0 = 1_800_000_000_000L
    private val min = 60_000L
    private fun txn(account: String, source: String, at: Long, type: String = TxnType.EXPENSE, deleted: Boolean = false,
                    merchant: String = "", id: String = "c") =
        Txn(id = id, amount = 50000, type = type, account = account, source = source, timestamp = at, deleted = deleted, merchant = merchant)

    private fun dup(c: Txn, n: Incoming, ref: String? = null) = Dedupe.isDuplicate(listOf(c), mapOf(c.id to ref), n)
    private fun inc(account: String, source: String, at: Long, type: String = TxnType.EXPENSE, merchant: String = "", ref: String? = null) =
        Incoming(type, account, source, at, merchant, ref)

    @Test fun twoRealLoadsTenMinutesApartAreKept() =
        assertFalse(dup(txn("Easypaisa", TxnSource.NOTIFICATION, t0), inc("Easypaisa", TxnSource.NOTIFICATION, t0 + 10 * min)))

    @Test fun secondAlertForTheSamePaymentIsMerged() =
        assertTrue(dup(txn("NayaPay", TxnSource.NOTIFICATION, t0), inc("NayaPay", TxnSource.NOTIFICATION, t0 + 30_000)))

    @Test fun twoPayeesInTwoMinutesAreTwoPayments() = assertFalse(
        dup(txn("SadaPay", TxnSource.NOTIFICATION, t0, merchant = "Ali"), inc("SadaPay", TxnSource.NOTIFICATION, t0 + min, merchant = "Sara"))
    )

    @Test fun smsFromUnknownSenderAndAppCopyAreMerged() =
        assertTrue(dup(txn("Bank", TxnSource.SMS, t0), inc("UBL", TxnSource.NOTIFICATION, t0 + 3 * min)))

    @Test fun unrelatedAccountsAreNotMerged() =
        assertFalse(dup(txn("NayaPay", TxnSource.SMS, t0), inc("UBL", TxnSource.NOTIFICATION, t0 + 3 * min)))

    @Test fun lateSmsIsStillTheSamePayment() =
        assertTrue(dup(txn("UBL", TxnSource.NOTIFICATION, t0, merchant = "ALI KHAN"), inc("UBL", TxnSource.SMS, t0 + 30 * min, merchant = "Ali Khan via Raast")))

    @Test fun differentPayeesAcrossChannelsAreKept() =
        assertFalse(dup(txn("UBL", TxnSource.NOTIFICATION, t0, merchant = "Daraz"), inc("UBL", TxnSource.SMS, t0 + 5 * min, merchant = "Foodpanda")))

    @Test fun sameReferenceIsOnePaymentEvenHoursApart() =
        assertTrue(dup(txn("UBL", TxnSource.NOTIFICATION, t0), inc("UBL", TxnSource.EMAIL, t0 + 300 * min, ref = "123456789"), ref = "123456789"))

    @Test fun differentReferencesAreTwoPayments() =
        assertFalse(dup(txn("UBL", TxnSource.NOTIFICATION, t0), inc("UBL", TxnSource.SMS, t0 + min, ref = "123456780"), ref = "123456789"))

    @Test fun ublEmailAndAppCopyAreMerged() =
        assertTrue(dup(txn("UBL", TxnSource.NOTIFICATION, t0), inc("UBL", TxnSource.EMAIL, t0 + 5 * min)))

    @Test fun manualEntryOnSameAccountIsMerged() =
        assertTrue(dup(txn("SadaPay", TxnSource.MANUAL, t0), inc("SadaPay", TxnSource.NOTIFICATION, t0 + 2 * min)))

    @Test fun manualEntryOnAnotherAccountIsKept() =
        assertFalse(dup(txn("Cash", TxnSource.MANUAL, t0), inc("SadaPay", TxnSource.NOTIFICATION, t0 + 2 * min)))

    @Test fun billAndBankAlertTheSameDayAreOne() =
        assertTrue(dup(txn("UBL", TxnSource.RECURRING, t0), inc("UBL", TxnSource.SMS, t0 + 6 * 60 * min)))

    @Test fun twoBillsWithTheSameAmountAreTwo() =
        assertFalse(dup(txn("UBL", TxnSource.RECURRING, t0, merchant = "Rent"), inc("UBL", TxnSource.RECURRING, t0, merchant = "Rent")))

    @Test fun moneyInAndMoneyOutAreNeverMerged() =
        assertFalse(dup(txn("SadaPay", TxnSource.NOTIFICATION, t0), inc("NayaPay", TxnSource.NOTIFICATION, t0 + min, TxnType.INCOME)))

    @Test fun deletedOnesDontCount() =
        assertFalse(dup(txn("UBL", TxnSource.SMS, t0, deleted = true), inc("UBL", TxnSource.NOTIFICATION, t0 + min)))

    @Test fun olderThanFortyFiveMinutesIsKept() =
        assertFalse(dup(txn("Bank", TxnSource.SMS, t0), inc("UBL", TxnSource.NOTIFICATION, t0 + 46 * min)))

    // Own-account transfers
    private val ublOut = txn("UBL", TxnSource.SMS, t0, id = "u")

    @Test fun moveToSadaPayIsPaired() = assertEquals(
        "u",
        Dedupe.transferPartner(
            listOf(ublOut), mapOf("u" to "PKR 10,000 transferred from your UBL A/C to SadaPay"),
            inc("SadaPay", TxnSource.NOTIFICATION, t0 + 2 * min, TxnType.INCOME), "You received Rs 10,000 from MUHAMMAD HASHIR",
            BankCatalog::mentions,
        )?.id,
    )

    @Test fun unrelatedMoneyInIsNotPaired() = assertNull(
        Dedupe.transferPartner(
            listOf(ublOut), mapOf("u" to "PKR 10,000 paid to Daraz"),
            inc("SadaPay", TxnSource.NOTIFICATION, t0 + 2 * min, TxnType.INCOME), "You received Rs 10,000 from Ali",
            BankCatalog::mentions,
        )
    )
}
