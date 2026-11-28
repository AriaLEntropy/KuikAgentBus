package com.kuikagentbus.ui.home

import kotlin.test.Test
import kotlin.test.assertTrue

class BusOpenSourceNoticesTest {

    @Test
    fun includesUpstreamCopyrightAndCompleteLicenses() {
        assertTrue(busOpenSourceNotices.contains("Apache License"))
        assertTrue(busOpenSourceNotices.contains("END OF TERMS AND CONDITIONS"))
        assertTrue(busOpenSourceNotices.contains("Copyright (c) 2026 dsh-mobile contributors"))
        assertTrue(busOpenSourceNotices.contains("MIT License"))
        assertTrue(busOpenSourceNotices.contains("THE SOFTWARE IS PROVIDED \"AS IS\""))
        assertTrue(busOpenSourceNotices.contains("https://github.com/botbus-io/botbus-protocol"))
    }
}
