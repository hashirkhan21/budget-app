package com.hashir.hisaab

import com.hashir.hisaab.sync.SheetLink
import org.junit.Assert.assertEquals
import org.junit.Test

class SheetLinkTest {
    private val link = "https://script.google.com/macros/s/AKfycbExample_123-abc/exec"

    @Test fun keepsAPlainLink() = assertEquals(link, SheetLink.clean(link))
    @Test fun dropsSpaces() = assertEquals(link, SheetLink.clean("  $link \n"))
    @Test fun dropsWordsCopiedWithIt() = assertEquals(link, SheetLink.clean("$link\n\njust sending again to copy in my phone"))
    @Test fun dropsWordsBeforeIt() = assertEquals(link, SheetLink.clean("this is the link $link"))
    @Test fun leavesOtherTextAlone() = assertEquals("not a link", SheetLink.clean(" not a link "))
}
