package com.nanovnape.companion.touch

/**
 * Enforces touch passthrough timing guards from docs/Req_V1.md (FR-14..FR-16):
 * - Coordinates clamped to [0, width-1] and [0, height-1]
 * - Drag `touch x y` throttled to at most once every 60 ms
 * - Release waits until at least 90 ms have elapsed since press start
 */
class TouchPacer(
    private val sendLine: (String) -> Unit,
    private val nowMs: () -> Long,
    private val sleepMs: (Long) -> Unit = { Thread.sleep(it) }
) {
    companion object {
        const val DRAG_THROTTLE_MS = 60L
        const val MIN_PRESS_HOLD_MS = 90L
    }

    private var active = false
    private var pressStartMs = 0L
    private var lastTouchSentMs = Long.MIN_VALUE
    private var lastX = 0
    private var lastY = 0

    fun onPress(rawX: Int, rawY: Int, width: Int, height: Int, enabled: Boolean) {
        if (!enabled) return
        val (x, y) = clamp(rawX, rawY, width, height)
        val now = nowMs()
        active = true
        pressStartMs = now
        lastTouchSentMs = now
        lastX = x
        lastY = y
        sendLine("touch $x $y")
    }

    fun onDrag(rawX: Int, rawY: Int, width: Int, height: Int, enabled: Boolean): Boolean {
        if (!enabled || !active) return false
        val (x, y) = clamp(rawX, rawY, width, height)
        val now = nowMs()
        if (now - lastTouchSentMs < DRAG_THROTTLE_MS) {
            return false
        }
        lastTouchSentMs = now
        lastX = x
        lastY = y
        sendLine("touch $x $y")
        return true
    }

    fun onRelease(rawX: Int, rawY: Int, width: Int, height: Int, enabled: Boolean) {
        if (!active) return
        val (x, y) = clamp(rawX, rawY, width, height)
        val elapsed = nowMs() - pressStartMs
        val remainingHold = MIN_PRESS_HOLD_MS - elapsed
        if (remainingHold > 0 && enabled) {
            sleepMs(remainingHold)
        }
        active = false
        lastX = x
        lastY = y
        if (enabled) {
            sendLine("release $x $y")
        }
    }

    fun cancel() {
        active = false
    }

    private fun clamp(x: Int, y: Int, width: Int, height: Int): Pair<Int, Int> {
        val maxX = (width - 1).coerceAtLeast(0)
        val maxY = (height - 1).coerceAtLeast(0)
        return x.coerceIn(0, maxX) to y.coerceIn(0, maxY)
    }
}
