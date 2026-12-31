package com.nanovnape.companion.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

enum class ZoomMode(val label: String, val scale: Float?) {
    FIT("Fit", null),
    X1("1×", 1f),
    X1_5("1.5×", 1.5f),
    X2("2×", 2f)
}

/**
 * Renders the NanoVNA framebuffer with nearest-neighbor scaling (FR-12, FR-13)
 * and forwards pointer taps/drags to device coordinates (FR-14..FR-16).
 */
@Composable
fun MirrorViewport(
    bitmap: Bitmap,
    zoomMode: ZoomMode,
    touchEnabled: Boolean,
    onPress: (x: Int, y: Int) -> Unit,
    onDrag: (x: Int, y: Int) -> Unit,
    onRelease: (x: Int, y: Int) -> Unit,
    onHoverCoord: (x: Int, y: Int) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val imageBitmap = bitmap.asImageBitmap()
    val aspect = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()
    var lastTouchX by remember { mutableIntStateOf(0) }
    var lastTouchY by remember { mutableIntStateOf(0) }

    Box(
        modifier = modifier
            .background(Color(0xFF0E1116))
            .fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val sizeModifier = Modifier.aspectRatio(aspect)

        Canvas(
            modifier = sizeModifier
                .pointerInput(bitmap.width, bitmap.height, touchEnabled, zoomMode) {
                    detectTapGestures(
                        onPress = { offset ->
                            val (dx, dy) = toDeviceCoords(
                                offset.x, offset.y,
                                size.width.toFloat(), size.height.toFloat(),
                                bitmap.width, bitmap.height
                            )
                            lastTouchX = dx
                            lastTouchY = dy
                            onHoverCoord(dx, dy)
                            onPress(dx, dy)
                            val released = tryAwaitRelease()
                            onRelease(lastTouchX, lastTouchY)
                            if (!released) onRelease(lastTouchX, lastTouchY)
                        }
                    )
                }
                .pointerInput(bitmap.width, bitmap.height, touchEnabled, zoomMode) {
                    detectDragGestures(
                        onDragEnd = { onRelease(lastTouchX, lastTouchY) },
                        onDragCancel = { onRelease(lastTouchX, lastTouchY) },
                        onDrag = { change, _ ->
                            val (dx, dy) = toDeviceCoords(
                                change.position.x, change.position.y,
                                size.width.toFloat(), size.height.toFloat(),
                                bitmap.width, bitmap.height
                            )
                            lastTouchX = dx
                            lastTouchY = dy
                            onHoverCoord(dx, dy)
                            onDrag(dx, dy)
                        }
                    )
                }
        ) {
            val targetWidth = when (val scale = zoomMode.scale) {
                null -> size.width.roundToInt()
                else -> (bitmap.width * scale).roundToInt().coerceAtMost(size.width.roundToInt())
            }
            val targetHeight = when (val scale = zoomMode.scale) {
                null -> size.height.roundToInt()
                else -> (bitmap.height * scale).roundToInt().coerceAtMost(size.height.roundToInt())
            }

            drawImage(
                image = imageBitmap,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(bitmap.width, bitmap.height),
                dstOffset = IntOffset(
                    x = ((size.width - targetWidth) / 2f).roundToInt(),
                    y = ((size.height - targetHeight) / 2f).roundToInt()
                ),
                dstSize = IntSize(targetWidth, targetHeight),
                filterQuality = FilterQuality.None
            )
        }
    }
}

private fun toDeviceCoords(
    px: Float,
    py: Float,
    viewW: Float,
    viewH: Float,
    devW: Int,
    devH: Int
): Pair<Int, Int> {
    val normX = if (viewW <= 0f) 0f else (px / viewW).coerceIn(0f, 0.9999f)
    val normY = if (viewH <= 0f) 0f else (py / viewH).coerceIn(0f, 0.9999f)
    return (normX * devW).toInt().coerceIn(0, devW - 1) to
        (normY * devH).toInt().coerceIn(0, devH - 1)
}
