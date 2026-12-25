package com.hashir.hisaab

import com.hashir.hisaab.detect.Patterns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternsTest {
    @Test fun wordsDropAmountsNumbersAndPayee() {
        val w = Patterns.words("Rs 1,500 moved to Ali Khan via Raast. TID 9981", "Ali Khan")
        assertTrue("moved" in w && "raast" in w && "tid" in w)
        assertFalse("ali" in w || "khan" in w || "1" in w)
    }

    @Test fun sameWordingDifferentPayeeMatches() {
        val a = Patterns.words("Rs 1,500 moved to Ali Khan via Raast. TID 9981", "Ali Khan")
        val b = Patterns.words("Rs 900 moved to Sara via Raast. TID 1234", "Sara")
        assertEquals(a, b)
    }

    @Test fun senderKeyIgnoresCase() = assertEquals("hbl", Patterns.senderKey("HBL-"))
}
