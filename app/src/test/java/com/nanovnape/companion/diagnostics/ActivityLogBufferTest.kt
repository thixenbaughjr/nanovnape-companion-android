package com.nanovnape.companion.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Test

class ActivityLogBufferTest {

    @Test
    fun capsEntriesAt200AndDropsOldest() {
        val log = ActivityLogBuffer()
        for (i in 1..250) {
            log.append("entry-$i")
        }

        val snap = log.snapshot()
        assertEquals(200, snap.size)
        assertEquals("entry-51", snap.first())
        assertEquals("entry-250", snap.last())
    }
}
