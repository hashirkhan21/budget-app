package com.hashir.hisaab

import com.hashir.hisaab.detect.BankCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BankCatalogTest {
    private fun bank(pkg: String, label: String) = BankCatalog.match(pkg, label)?.account

    @Test fun knownPackages() {
        assertEquals("UBL", bank("app.com.brd", "UBL Digital"))
        assertEquals("JazzCash", bank("com.techlogix.mobilinkcustomer", "JazzCash"))
        assertEquals("Meezan", bank("invo8.meezan.mb", "Meezan Bank"))
        assertEquals("Askari", bank("com.askari", "Askari Mobile"))
    }

    @Test fun byName() {
        assertEquals("HBL", bank("com.example.mobile", "HBL Mobile"))
        assertEquals("HBL Konnect", bank("com.example.wallet", "HBL Konnect"))
        assertEquals("MCB", bank("com.example.live", "MCB Live"))
        assertEquals("Allied Bank", bank("com.example.app", "myABL"))
    }

    @Test fun otherAppsAreNotBanks() {
        assertNull(bank("com.whatsapp", "WhatsApp"))
        assertNull(bank("com.google.android.youtube", "YouTube"))
        assertNull(bank("com.foodpanda.android", "foodpanda"))
    }

    @Test fun smsAccountMatch() {
        assertTrue(BankCatalog.mentions("HBL: PKR 500 debited", "HBL"))
        assertFalse(BankCatalog.mentions("You paid at HBLX store", "HBL"))
        assertFalse(BankCatalog.mentions("Cash withdrawal", "Cash"))
    }
}
