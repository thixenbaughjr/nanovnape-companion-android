package com.nanovnape.companion.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NanoVnaProtocolEngineTest {

    @Test
    fun detectsHAndH4FromCaptureSize() {
        val engine = NanoVnaProtocolEngine()

        val hModel = engine.applyCaptureFrame(ByteArray(DisplayModel.H.byteCount))
        assertEquals(DisplayModel.H, hModel)
        assertEquals(320, engine.model.width)
        assertEquals(240, engine.model.height)

        val h4Model = engine.applyCaptureFrame(ByteArray(DisplayModel.H4.byteCount))
        assertEquals(DisplayModel.H4, h4Model)
        assertEquals(480, engine.model.width)
        assertEquals(320, engine.model.height)
    }

    @Test
    fun applyFillDecodesBigEndianRgb565White() {
        val engine = NanoVnaProtocolEngine(DisplayModel.H)
        // RGB565 white = 0xFFFF
        engine.applyFill(Rect(10, 20, 4, 2), byteArrayOf(0xFF.toByte(), 0xFF.toByte()))

        assertEquals(0xFFFFFFFF.toInt(), engine.framebufferArgb[20 * 320 + 10])
        assertEquals(0xFFFFFFFF.toInt(), engine.framebufferArgb[21 * 320 + 13])
        assertEquals(0x00000000, engine.framebufferArgb[0])
    }

    @Test
    fun resyncScansUpTo96BytesAndIncrementsCounter() {
        val engine = NanoVnaProtocolEngine(DisplayModel.H)
        val buffer = ByteArray(120) { 0x55 }
        val marker = "ch> ".toByteArray(Charsets.US_ASCII)
        marker.copyInto(buffer, destinationOffset = 40)

        val idx = engine.findResyncOffset(buffer, startIndex = 0)
        assertEquals(40, idx)
        assertEquals(1, engine.resyncCount)

        val farBuffer = ByteArray(120) { 0x55 }
        marker.copyInto(farBuffer, destinationOffset = 105)
        assertNull(engine.findResyncOffset(farBuffer, startIndex = 0))
        assertNotNull(engine.findResyncOffset(farBuffer, startIndex = 12))
    }
}
