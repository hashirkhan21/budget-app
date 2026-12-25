package com.hashir.hisaab

import com.hashir.hisaab.detect.TxnParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Made-up alerts in the wording SadaPay, NayaPay, Easypaisa, JazzCash and UBL use. */
class TxnParserTest {
    private fun spent(text: String, amount: Double, merchant: String? = null) {
        val p = TxnParser.parse(text, fromWallet = true)
        assertNotNull("not recognised: $text", p)
        assertFalse("read as income: $text", p!!.isIncome)
        assertTrue("unsure: $text", p.sure)
        assertEquals(text, Math.round(amount * 100), p.amount)
        if (merchant != null) assertEquals(text, merchant, p.merchant)
    }

    private fun received(text: String, amount: Double, merchant: String? = null) {
        val p = TxnParser.parse(text, fromWallet = true)
        assertNotNull("not recognised: $text", p)
        assertTrue("read as spending: $text", p!!.isIncome)
        assertEquals(text, Math.round(amount * 100), p.amount)
        if (merchant != null) assertEquals(text, merchant, p.merchant)
    }

    @Test fun sadaPaySent() = spent("SadaPay\nYou sent Rs. 1,500 to Ali Khan", 1500.0, "Ali Khan")
    @Test fun sadaPayCard() = spent("SadaPay\nRs1,200 spent at Daraz", 1200.0, "Daraz")
    @Test fun nayaPaySent() = spent("NayaPay\nYou have sent PKR 2,500.00 to Bilal via Raast. Available balance PKR 10,000", 2500.0)
    @Test fun nayaPayReceived() = received("NayaPay\nRs 2,000.00 received from Ahmed", 2000.0, "Ahmed")
    @Test fun nayaPayGot() = received("NayaPay\nYou’ve got Rs. 500 from Sara", 500.0, "Sara")
    @Test fun easypaisaPaid() = spent("Payment successful\nPKR 750 paid to Foodpanda", 750.0, "Foodpanda")
    @Test fun easypaisaLoad() = spent("Easypaisa\nMobile load of Rs. 300 successful", 300.0)
    @Test fun amountWithoutRs() = spent("Transfer Successful\nAmount: 3,000 transferred to Bilal", 3000.0)
    @Test fun raastReceived() = received("Raast payment of Rs 5,000 received from Ali", 5000.0)
    @Test fun sentToYou() = received("Rs. 1,000 sent to your account by Bilal", 1000.0)
    @Test fun walletAdded() = received("Money Received\nPKR 10,000 has been added to your wallet", 10000.0)
    // UBL card charges come by SMS from a short code, worded "is charged ... for PKR".
    @Test fun ublCardCharge() = spent("UBL MasterCard *-4365 is charged on 14/12/26 at 01:15 PM for PKR 350.00 at FOODPANDA. " +
        "Avl Limit PKR 50,000.00. For queries call 111-825-888", 350.0, "FOODPANDA")
    @Test fun ublCardChargeAvailLimit() = spent("UBL MasterCard *-4365 is charged on 14/12/26 at 01:15 PM for PKR 3,500.00 at " +
        "Imtiaz Store. Avail. Limit: PKR 46,500.00", 3500.0, "Imtiaz Store")
    @Test fun ublCardChargeAvailableBal() = spent("UBL MasterCard *-4365 is charged on 14/12/26 at 01:15 PM for PKR 35.50. " +
        "Available Bal PKR 1,000", 35.5)
    @Test fun ublDebit() = spent("UBL: Your A/C ****1234 has been debited with PKR 4,250.00 on 13-12-2026. Avl Bal PKR 20,000", 4250.0)
    @Test fun ublCredit() = received("UBL: PKR 15,000.00 credited to your A/C ****1234 from HASSAN. Avl Bal PKR 35,000", 15000.0)

    @Test fun ublEmailWithSafetyFooter() = spent(
        "UBL netbanking: Transaction Alert for Account No: 34*****62\nDear MUHAMMAD HASHIR KHAN ,\n\n" +
            "You paid PKR. 5,000.00 to MUHAMMAD HASHIR KHAN via Raast.\n\nTransaction Type: Inter Bank Funds Transfer Raast\n\n" +
            "For any query please call UBL contact center at 111-825-888.\n\nPlease remember that UBL Netbanking will never ask you " +
            "for any information through an email. Any such email received is a scam/fraud. If you have provided any information " +
            "immediately change your Netbanking Password and Pin Information.",
        5000.0, "MUHAMMAD HASHIR KHAN",
    )
    @Test fun bankSmsWithOtpWarning() = spent(
        "PKR 2,000.00 has been debited from your A/C ****62 via Raast to ALI. Never share your OTP or PIN with anyone. For queries call 111-825-888",
        2000.0,
    )
    @Test fun jazzCashSent() = spent("JazzCash\nYou have successfully sent Rs. 1,000.00 to Ali Raza. TID: 123456789. Never share your MPIN.", 1000.0, "Ali Raza")
    @Test fun jazzCashReceived() = received("JazzCash\nYou have received Rs. 2,500.00 from Sara Khan. TID: 987654321.", 2500.0, "Sara Khan")
    @Test fun otpWithWarningIsStillSkipped() =
        assertNull(TxnParser.parse("Your OTP for a payment of Rs 500 is 123456. Do not share it with anyone.", fromWallet = true))

    @Test fun jazzCashIsNotAMobileBill() =
        assertEquals("Transfers", com.hashir.hisaab.data.CategoryGuess.guess("Ali Raza JazzCash You have sent Rs. 1,000 to Ali Raza", false))

    @Test fun balanceIsNotTheAmount() {
        val p = TxnParser.parse("Available balance PKR 10,000. You sent PKR 200 to Asad", fromWallet = true)
        assertEquals(20000L, p!!.amount)
    }

    @Test fun otpIsSkipped() = assertNull(TxnParser.parse("Your OTP is 123456 for a payment of Rs 500", fromWallet = true))
    @Test fun promoIsSkipped() = assertNull(TxnParser.parse("Get cashback upto Rs 500 on your next bill. Limited time offer!", fromWallet = true))

    @Test fun walletAlertWithNoDirectionWaitsForYou() {
        val p = TxnParser.parse("NayaPay\nRs. 999 Ali", fromWallet = true)
        assertNotNull(p)
        assertFalse(p!!.sure)
        assertFalse(p.isIncome)
        assertNull(TxnParser.parse("NayaPay\nRs. 999 Ali", fromWallet = false))
    }

    // From the review: names and words that contain "bal" or "limit" are not balances.
    @Test fun iqbalIsNotABalance() = received("Muhammad Iqbal sent you Rs 5,000", 5000.0)
    @Test fun globalMartIsNotABalance() = spent("Paid at GLOBAL MART Rs 1,500", 1500.0)
    @Test fun unlimitedIsNotALimit() = spent("You paid Rs 999 for the Unlimited bundle", 999.0)

    // From the review: the number before "Rs" on the line above isn't the amount.
    @Test fun tidBeforeAmount() = spent("TID 4829103\nRs 500 sent to Ali", 500.0)
    @Test fun accountBeforeAmount() = spent("A/C ****1234\nPKR 5,000 debited via Raast", 5000.0)
    @Test fun feeBeforeTransfer() = spent("Fee Rs 25 charged on your transfer of Rs 5,000 to Ali", 5000.0)
    @Test fun amountAfterNumberedReference() = spent("Ref 778812 PKR 1,250.50 paid to KE", 1250.5)
    @Test fun balanceAfterAmountStillIgnored() = spent("Rs. 800 paid to Careem. Bal Rs. 12,000", 800.0)

    @Test fun referenceIsRead() {
        assertEquals("123456789", TxnParser.reference("You have sent Rs. 1,000.00 to Ali. TID: 123456789."))
        assertEquals("FT2634812345", TxnParser.reference("PKR 5,000 debited. Ref No. FT2634812345"))
        assertNull(TxnParser.reference("You sent Rs 500 to Ali"))
    }

    // Review A10 to A12: real alerts with ad or warning words, money paid to you, and payments not done yet.
    @Test fun realAlertWithLoginLineIsRead() {
        val p = TxnParser.parse("Rs 1,200 debited from your A/C for Daraz. Log in to the app to see details")!!
        assertEquals(120000L, p.amount); assertFalse(p.isIncome)
    }

    @Test fun billReminderThatSaysPaidIsRead() =
        assertEquals(200000L, TxnParser.parse("Bill reminder: Rs 2,000 paid to K-Electric")!!.amount)

    @Test fun billDueIsSkipped() = assertNull(TxnParser.parse("Your K-Electric bill of Rs 2,000 is due on 5 Jan"))

    @Test fun reversalIsMoneyIn() {
        val p = TxnParser.parse("Rs 5,000 credited against failed ATM transaction")!!
        assertTrue(p.isIncome); assertEquals(500000L, p.amount)
    }

    @Test fun paidYouIsIncome() {
        assertTrue(TxnParser.parse("Ali paid you Rs 500")!!.isIncome)
        val p = TxnParser.parse("Rs 1,000 transferred to you by Sara Khan")!!
        assertTrue(p.isIncome); assertEquals("Sara Khan", p.merchant)
        assertTrue(TxnParser.parse("Ahmed sent Rs 1,000 to you")!!.isIncome)
    }

    @Test fun processingAndRequestsAreSkipped() {
        assertNull(TxnParser.parse("Your transfer of Rs 3,000 to Ali is being processed"))
        assertNull(TxnParser.parse("You received a request of Rs 500 from Ali"))
    }

    @Test fun adWithoutPaymentStillSkipped() =
        assertNull(TxnParser.parse("Win Rs 50,000! Log in now and avail the discount", fromWallet = true))

    @Test fun urduRupees() {
        val p = TxnParser.parse("آپ نے 1,500 روپے علی کو بھیجے")!!
        assertEquals(150000L, p.amount); assertFalse(p.isIncome)
        assertTrue(TxnParser.parse("آپ کو 2,000 روپے موصول ہوئے")!!.isIncome)
        assertTrue(TxnParser.looksLikeMoney("۵۰۰ روپے"))
    }

    // Looser reading for wording the lists don't know, used for linked apps and known SMS senders.
    @Test fun looseReadsUnknownWording() {
        val p = TxnParser.loose("Easypaisa: Transaction of 2,500.00 completed. Ref 88213344")!!
        assertEquals(250000L, p.amount); assertFalse(p.sure)
        assertTrue(TxnParser.loose("IBFT 5,000.00 credited A/C 1234")!!.isIncome)
    }

    @Test fun looseStillSkipsCodesAndAds() {
        assertNull(TxnParser.loose("Your OTP for transaction of Rs 500 is 4421"))
        assertNull(TxnParser.loose("Big sale! 50% off everything"))
    }
}
