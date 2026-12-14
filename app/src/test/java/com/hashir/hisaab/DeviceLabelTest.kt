package com.hashir.hisaab

import com.hashir.hisaab.sync.Device
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceLabelTest {
    @Test fun splitsIdAndName() {
        assertEquals("abc-1", Device.idOf("abc-1|Samsung SM-S731B"))
        assertEquals("Samsung SM-S731B", Device.nameOf("abc-1|Samsung SM-S731B"))
    }

    @Test fun nameMissing() {
        assertEquals("another phone", Device.nameOf("abc-1"))
    }
}
