package com.nanovnape.companion.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class DisplayModel(val width: Int, val height: Int) {
    H(320, 240),
    H4(480, 320);

    val pixelCount: Int get() = width * height
    val byteCount: Int get() = pixelCount * 2
}

sealed interface PacketEvent {
    data class ModelDetected(val model: DisplayModel) : PacketEvent
    data class FrameUpdated(val dirtyRect: Rect) : PacketEvent
    data class Resynced(val skippedBytes: Int) : PacketEvent
    data class NeedsMoreData(val requiredBytes: Int) : PacketEvent
}

data class Rect(val x: Int, val y: Int, val w: Int, val h: Int)

/**
 * Pure Kotlin framebuffer & packet decoder aligned with docs/Req_V1.md
 * (FR-06, FR-07, FR-09, FR-10, FR-11, NFR-01).
 */
class NanoVnaProtocolEngine(
    initialModel: DisplayModel = DisplayModel.H
) {
    companion object {
        private val TRAILER = byteArrayOf('c'.code.toByte(), 'h'.code.toByte(), '>'.code.toByte(), ' '.code.toByte())
        private const val MAX_RESYNC_SCAN = 96
    }

    // NFR-01: Single preallocated 65,536-entry RGB565 -> ARGB8888 LUT
    val rgb565ToArgbLut: IntArray = IntArray(65536) { rgb565 ->
        val r5 = (rgb565 ushr 11) and 0x1F
        val g6 = (rgb565 ushr 5) and 0x3F
        val b5 = rgb565 and 0x1F

        val r8 = (r5 * 255 + 15) / 31
        val g8 = (g6 * 255 + 31) / 63
        val b8 = (b5 * 255 + 15) / 31

        (0xFF shl 24) or (r8 shl 16) or (g8 shl 8) or b8
    }

    var model: DisplayModel = initialModel
        private set

    var framebufferArgb: IntArray = IntArray(initialModel.pixelCount)
        private set

    var resyncCount: Int = 0
        private set

    internal fun recordResync() {
        resyncCount++
    }

    fun ensureModel(newModel: DisplayModel): Boolean {
        if (newModel == model && framebufferArgb.size == newModel.pixelCount) return false
        model = newModel
        framebufferArgb = IntArray(newModel.pixelCount)
        return true
    }

    fun applyCaptureFrame(rgb565BigEndian: ByteArray, offset: Int = 0): DisplayModel {
        val hBytes = DisplayModel.H.byteCount
        val h4Bytes = DisplayModel.H4.byteCount
        val available = rgb565BigEndian.size - offset
        require(available >= hBytes) { "Capture buffer too small: $available" }

        val detected = if (available >= h4Bytes) DisplayModel.H4 else DisplayModel.H
        ensureModel(detected)

        val count = detected.pixelCount
        val out = framebufferArgb
        var i = offset
        for (p in 0 until count) {
            val hi = rgb565BigEndian[i].toInt() and 0xFF
            val lo = rgb565BigEndian[i + 1].toInt() and 0xFF
            out[p] = rgb565ToArgbLut[(hi shl 8) or lo]
            i += 2
        }
        return detected
    }

    fun applyBulk(rect: Rect, rgb565BigEndian: ByteArray, offset: Int = 0) {
        val expectedBytes = rect.w * rect.h * 2
        require(rgb565BigEndian.size - offset >= expectedBytes) { "Bulk payload truncated" }

        val out = framebufferArgb
        val stride = model.width
        var src = offset
        for (row in 0 until rect.h) {
            val py = rect.y + row
            if (py !in 0 until model.height) {
                src += rect.w * 2
                continue
            }
            var dst = py * stride + rect.x
            for (col in 0 until rect.w) {
                val hi = rgb565BigEndian[src].toInt() and 0xFF
                val lo = rgb565BigEndian[src + 1].toInt() and 0xFF
                if ((rect.x + col) in 0 until stride) {
                    out[dst] = rgb565ToArgbLut[(hi shl 8) or lo]
                }
                dst++
                src += 2
            }
        }
    }

    fun applyFill(rect: Rect, rgb565BigEndian: ByteArray, offset: Int = 0) {
        require(rgb565BigEndian.size - offset >= 2) { "Fill payload truncated" }
        val hi = rgb565BigEndian[offset].toInt() and 0xFF
        val lo = rgb565BigEndian[offset + 1].toInt() and 0xFF
        val color = rgb565ToArgbLut[(hi shl 8) or lo]

        val out = framebufferArgb
        val stride = model.width
        for (row in 0 until rect.h) {
            val py = rect.y + row
            if (py !in 0 until model.height) continue
            val rowStart = py * stride
            for (col in 0 until rect.w) {
                val px = rect.x + col
                if (px in 0 until stride) {
                    out[rowStart + px] = color
                }
            }
        }
    }

    /**
     * FR-11: Scans up to 96 bytes ahead for the next `ch> ` resync marker.
     * Returns the index of the marker, or -1 if not found within the window.
     */
    fun findResyncOffset(buffer: ByteArray, startIndex: Int = 0): Int? {
        val limit = minOf(buffer.size - TRAILER.size, startIndex + MAX_RESYNC_SCAN)
        for (i in startIndex..limit) {
            if (i < 0) continue
            if (buffer[i] == TRAILER[0] &&
                buffer[i + 1] == TRAILER[1] &&
                buffer[i + 2] == TRAILER[2] &&
                buffer[i + 3] == TRAILER[3]
            ) {
                val skipped = i - startIndex
                if (skipped > 0) resyncCount++
                return i
            }
        }
        return null
    }

    fun readBigEndianRect(header: ByteArray, offset: Int = 0): Rect {
        val bb = ByteBuffer.wrap(header, offset, 8).order(ByteOrder.BIG_ENDIAN)
        return Rect(
            x = bb.short.toInt() and 0xFFFF,
            y = bb.short.toInt() and 0xFFFF,
            w = bb.short.toInt() and 0xFFFF,
            h = bb.short.toInt() and 0xFFFF
        )
    }
}
