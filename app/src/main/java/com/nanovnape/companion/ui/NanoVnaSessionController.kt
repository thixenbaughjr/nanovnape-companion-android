package com.nanovnape.companion.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.hardware.usb.UsbDevice
import android.net.Uri
import com.nanovnape.companion.diagnostics.ActivityLogBuffer
import com.nanovnape.companion.export.PngExporter
import com.nanovnape.companion.export.SafTouchstoneExporter
import com.nanovnape.companion.export.SweepData
import com.nanovnape.companion.export.TouchstoneExporter
import com.nanovnape.companion.serial.ConnectionState
import com.nanovnape.companion.serial.NanoVnaSerialController
import com.nanovnape.companion.serial.SerialPortProvider
import com.nanovnape.companion.serial.UsbSerialDeviceInfo
import com.nanovnape.companion.touch.TouchPacer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SessionUiState(
    val connectionState: ConnectionState = ConnectionState.NOT_CONNECTED,
    val devices: List<UsbSerialDeviceInfo> = emptyList(),
    val selectedDeviceId: Int? = null,
    val liveRefresh: Boolean = false,
    val touchEnabled: Boolean = true,
    val zoomMode: ZoomMode = ZoomMode.FIT,
    val hoverX: Int = 0,
    val hoverY: Int = 0,
    val statusMessage: String = "Ready",
    val logs: List<String> = emptyList()
)

class NanoVnaSessionController(
    private val context: Context,
    private val provider: SerialPortProvider,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    private val logBuffer = ActivityLogBuffer()
    private val _uiState = MutableStateFlow(SessionUiState())
    val uiState: StateFlow<SessionUiState> = _uiState.asStateFlow()

    val framebufferBitmap: Bitmap = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.BLACK)
    }

    private val serial = NanoVnaSerialController(
        provider = provider,
        onStateChanged = { s -> updateState { copy(connectionState = s) } },
        onLog = ::log
    )

    private val touchPacer = TouchPacer(
        sendLine = { line -> serial.sendCommand("$line\r") },
        nowMs = nowMs
    )

    private var pendingTouchstoneTwoPort: Boolean? = null

    fun refreshDevices(includeAllPorts: Boolean = false) {
        val found = serial.enumerateDevices(includeAllPorts)
        val currentId = _uiState.value.selectedDeviceId
        val nextId = currentId?.takeIf { id -> found.any { it.deviceId == id } } ?: found.firstOrNull()?.deviceId
        updateState { copy(devices = found, selectedDeviceId = nextId, statusMessage = "Found ${found.size} port(s)") }
        log("Enumerated ${found.size} USB serial port(s)")
    }

    fun selectDevice(deviceId: Int) {
        updateState { copy(selectedDeviceId = deviceId) }
    }

    fun connectSelected(deviceId: Int? = _uiState.value.selectedDeviceId) {
        val target = _uiState.value.devices.firstOrNull { it.deviceId == deviceId } ?: run {
            refreshDevices(includeAllPorts = false)
            _uiState.value.devices.firstOrNull()
        } ?: run {
            updateState { copy(statusMessage = "No NanoVNA CDC-ACM device found") }
            return
        }
        val ok = serial.connect(target)
        updateState {
            copy(
                selectedDeviceId = target.deviceId,
                statusMessage = if (ok) "Connected to ${target.deviceName}" else "Connect failed"
            )
        }
        if (ok && _uiState.value.liveRefresh) {
            serial.enableLiveRefresh()
        }
    }

    fun onUsbPermissionResult(device: UsbDevice, granted: Boolean) {
        if (!granted) {
            log("USB permission denied for ${device.deviceName}")
            updateState { copy(statusMessage = "USB permission denied") }
            return
        }
        refreshDevices(includeAllPorts = true)
        connectSelected(device.deviceId)
    }

    fun onUsbDetached() {
        serial.handleUnexpectedUnplug()
        updateState { copy(liveRefresh = false, statusMessage = "USB device detached") }
    }

    fun disconnect() {
        serial.disconnect()
        updateState { copy(liveRefresh = false, statusMessage = "Disconnected") }
    }

    fun toggleLiveRefresh(enabled: Boolean) {
        updateState { copy(liveRefresh = enabled) }
        if (_uiState.value.connectionState == ConnectionState.CONNECTED) {
            serial.sendCommand(if (enabled) "refresh on\r" else "refresh off\r")
        }
    }

    fun setTouchEnabled(enabled: Boolean) {
        if (!enabled) touchPacer.cancel()
        updateState { copy(touchEnabled = enabled) }
    }

    fun setZoomMode(mode: ZoomMode) {
        updateState { copy(zoomMode = mode) }
    }

    fun updateHover(x: Int, y: Int) {
        updateState { copy(hoverX = x, hoverY = y) }
    }

    fun onTouchPress(x: Int, y: Int) {
        val st = _uiState.value
        touchPacer.onPress(x, y, framebufferBitmap.width, framebufferBitmap.height, canSendTouch(st))
    }

    fun onTouchDrag(x: Int, y: Int) {
        val st = _uiState.value
        touchPacer.onDrag(x, y, framebufferBitmap.width, framebufferBitmap.height, canSendTouch(st))
    }

    fun onTouchRelease(x: Int, y: Int) {
        val st = _uiState.value
        touchPacer.onRelease(x, y, framebufferBitmap.width, framebufferBitmap.height, canSendTouch(st))
    }

    fun exportPng(): Result<Uri> = runCatching {
        val pixels = IntArray(framebufferBitmap.width * framebufferBitmap.height)
        framebufferBitmap.getPixels(pixels, 0, framebufferBitmap.width, 0, 0, framebufferBitmap.width, framebufferBitmap.height)
        val uri = PngExporter.saveToPictures(context, pixels, framebufferBitmap.width, framebufferBitmap.height)
        log("Saved PNG: $uri")
        updateState { copy(statusMessage = "PNG exported") }
        uri
    }.onFailure { err ->
        log("PNG export failed: ${err.message}")
        updateState { copy(statusMessage = "PNG export failed") }
    }

    fun beginTouchstoneExport(twoPort: Boolean) {
        pendingTouchstoneTwoPort = twoPort
    }

    fun formatTouchstone(sweep: SweepData, twoPort: Boolean): String {
        val wasLive = _uiState.value.liveRefresh
        serial.prepareForExportAndDiscard()
        return try {
            if (twoPort) TouchstoneExporter.formatS2p(sweep) else TouchstoneExporter.formatS1p(sweep)
        } finally {
            if (wasLive) serial.resumeAfterExport()
        }
    }

    fun exportPendingTouchstone(uri: Uri, sweep: SweepData): Result<Unit> = runCatching {
        val twoPort = pendingTouchstoneTwoPort ?: false
        val text = formatTouchstone(sweep, twoPort)
        SafTouchstoneExporter.writeToUri(context, uri, text)
        log("Exported ${SafTouchstoneExporter.suggestedFileName(twoPort)} to $uri")
        updateState { copy(statusMessage = "Touchstone exported") }
    }.onFailure { err ->
        log("Touchstone export failed: ${err.message}")
        updateState { copy(statusMessage = "Touchstone export failed") }
    }.also {
        pendingTouchstoneTwoPort = null
    }

    private fun canSendTouch(st: SessionUiState): Boolean =
        st.touchEnabled && st.connectionState == ConnectionState.CONNECTED

    private fun log(msg: String) {
        logBuffer.append(msg)
        updateState { copy(logs = logBuffer.snapshot()) }
    }

    private fun updateState(transform: SessionUiState.() -> SessionUiState) {
        _uiState.value = _uiState.value.transform()
    }
}