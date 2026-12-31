package com.nanovnape.companion.touch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchPacerTest {

    @Test
    fun pressClampsCoordinatesAndSendsTouch() {
        var now = 1000L
        val sent = mutableListOf<String>()
        val pacer = TouchPacer(sendLine = sent::add, nowMs = { now })

        pacer.onPress(rawX = -10, rawY = 999, width = 320, height = 240, enabled = true)

        assertEquals(listOf("touch 0 239"), sent)
    }

    @Test
    fun dragIsThrottledTo60ms() {
        var now = 1000L
        val sent = mutableListOf<String>()
        val pacer = TouchPacer(sendLine = sent::add, nowMs = { now })

        pacer.onPress(100, 100, 480, 320, enabled = true)
        now = 1040L
        assertFalse(pacer.onDrag(120, 100, 480, 320, enabled = true))

        now = 1065L
        assertTrue(pacer.onDrag(140, 100, 480, 320, enabled = true))
        assertEquals(listOf("touch 100 100", "touch 140 100"), sent)
    }

    @Test
    fun releaseWaitsFor90msMinimumHold() {
        var now = 500L
        val slept = mutableListOf<Long>()
        val sent = mutableListOf<String>()
        val pacer = TouchPacer(
            sendLine = sent::add,
            nowMs = { now },
            sleepMs = { ms ->
                slept += ms
                now += ms
            }
        )

        pacer.onPress(50, 60, 320, 240, enabled = true)
        now = 530L // only 30 ms elapsed; needs 60 ms more
        pacer.onRelease(50, 60, 320, 240, enabled = true)

        assertEquals(listOf(60L), slept)
        assertEquals(listOf("touch 50 60", "release 50 60"), sent)
    }
}
