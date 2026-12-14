package com.hashir.hisaab

import com.hashir.hisaab.detect.Detector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Two payments worded the same are two payments; the same alert shown twice is one. */
class DetectorKeyTest {
    private val text = "SadaPay\nYou sent Rs. 500 to Ali"

    @Test fun samePaymentTwiceIsOne() =
        assertEquals(Detector.hashOf("com.sadapay.app", text, "0|k|1000"), Detector.hashOf("com.sadapay.app", text, "0|k|1000"))

    @Test fun twoPaymentsWordedTheSameAreTwo() =
        assertNotEquals(Detector.hashOf("com.sadapay.app", text, "0|k|1000"), Detector.hashOf("com.sadapay.app", text, "0|k|2000"))

    @Test fun twoSmsAtDifferentTimesAreTwo() =
        assertNotEquals(Detector.hashOf("UBL", text, "sms|1000"), Detector.hashOf("UBL", text, "sms|61000"))
}
