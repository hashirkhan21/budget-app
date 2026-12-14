package com.hashir.hisaab

import com.hashir.hisaab.detect.TxnParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Made-up alerts in the wording SadaPay, NayaPay, Easypaisa and UBL use. */
class TxnParserTest {
    private fun spent(text: String, amount: Double, merchant: String? = null) {
        val p = TxnParser.parse(text, fromWallet = true)
        assertNotNull("not recognised: $text", p)
        assertFalse("read as income: $text", p!!.isIncome)
        assertTrue("unsure: $text", p.sure)
        assertEquals(text, amount, p.amount, 0.001)
        if (merchant != null) assertEquals(text, merchant, p.merchant)
    }

    private fun received(text: String, amount: Double, merchant: String? = null) {
        val p = TxnParser.parse(text, fromWallet = true)
        assertNotNull("not recognised: $text", p)
        assertTrue("read as spending: $text", p!!.isIncome)
        assertEquals(text, amount, p.amount, 0.001)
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
    @Test fun ublDebit() = spent("UBL: Your A/C ****1234 has been debited with PKR 4,250.00 on 13-12-2026. Avl Bal PKR 20,000", 4250.0)
    @Test fun ublCredit() = received("UBL: PKR 15,000.00 credited to your A/C ****1234 from HASSAN. Avl Bal PKR 35,000", 15000.0)

    @Test fun balanceIsNotTheAmount() {
        val p = TxnParser.parse("Available balance PKR 10,000. You sent PKR 200 to Asad", fromWallet = true)
        assertEquals(200.0, p!!.amount, 0.001)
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
}
