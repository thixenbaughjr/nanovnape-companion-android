package com.nanovnape.companion.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.hardware.usb.UsbDevice
import android.net.Uri
import com.nanovnape.companion.diagnostics.ActivityLogBuffer
import com.nanovnape.companion.export.NanoVnaSweepParser
import com.nanovnape.companion.export.PngExporter
import com.nanovnape.companion.export.SafTouchstoneExporter
import com.nanovnape.companion.export.SweepData
import com.nanovnape.companion.export.TouchstoneExporter
import com.nanovnape.companion.protocol.DisplayModel
import com.nanovnape.companion.protocol.NanoVnaProtocolEngine
import com.nanovnape.companion.serial.ConnectionState
import com.nanovnape.companion.serial.NanoVnaSerialController
import com.nanovnape.companion.serial.SerialPortProvider
import com.nanovnape.companion.serial.UsbSerialDeviceInfo
import com.nanovnape.companion.touch.TouchPacer
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

data class SessionUiState(
    val connectionState: ConnectionState = ConnectionState.NOT_CONNECTED,
    val devices: List<UsbSerialDeviceInfo> = emptyList(),
    val selectedDeviceId: Int? = null,
    val liveRefresh: Boolean = false,
    val touchEnabled: Boolean = true,
    val zoomMode: ZoomMode = ZoomMode.FIT,
    val hoverX: Int = 0,
    val hoverY: Int = 0,
    val frameSeq: Long = 0L,
    val hasSweepData: Boolean = false,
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

    private val readerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var readerJob: Job? = null
    private val protocolEngine = NanoVnaProtocolEngine()
    private val rxBuffer = ByteArrayOutputStream(DisplayModel.H4.byteCount * 2)

    @Volatile
    var framebufferBitmap: Bitmap = Bitmap.createBitmap(
        DisplayModel.H.width,
        DisplayModel.H.height,
        Bitmap.Config.ARGB_8888
    ).apply {
        eraseColor(Color.BLACK)
    }
        private set

    @Volatile
    var latestSweepData: SweepData? = null
        private set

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
        if (ok) {
            startReaderLoop()
            if (_uiState.value.liveRefresh) {
                serial.enableLiveRefresh()
            }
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
        stopReaderLoop()
        serial.handleUnexpectedUnplug()
        updateState { copy(liveRefresh = false, statusMessage = "USB device detached") }
    }

    fun disconnect() {
        stopReaderLoop()
        serial.disconnect()
        updateState { copy(liveRefresh = false, statusMessage = "Disconnected") }
    }

    fun release() {
        disconnect()
        readerScope.cancel()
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
        val bmp = framebufferBitmap
        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val uri = PngExporter.saveToPictures(context, pixels, bmp.width, bmp.height)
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

    fun captureSweepData(twoPort: Boolean = false): Result<SweepData> = runCatching {
        val wasLive = _uiState.value.liveRefresh
        check(serial.prepareForExportAndDiscard()) { "Serial session is not open" }
        try {
            val freqText = readCommandOutput("frequencies\r", budgetMs = 2500L)
            val s11Text = readCommandOutput("data 0\r", budgetMs = 2500L)
            val s21Text = if (twoPort) readCommandOutput("data 1\r", budgetMs = 2500L) else null
            val sweep = NanoVnaSweepParser.buildSweepData(
                frequenciesOutput = freqText,
                data0Output = s11Text,
                data1Output = s21Text,
                requireTwoPort = twoPort
            ).getOrThrow()
            latestSweepData = sweep
            updateState {
                copy(
                    hasSweepData = true,
                    statusMessage = "Captured ${sweep.frequenciesHz.size} pts"
                )
            }
            sweep
        } finally {
            if (wasLive) serial.resumeAfterExport()
        }
    }.onFailure { err ->
        log("Sweep capture failed: ${err.message}")
        updateState { copy(statusMessage = "Sweep capture failed") }
    }

    fun formatTouchstone(sweep: SweepData, twoPort: Boolean, pauseSerial: Boolean = true): String {
        val wasLive = pauseSerial && _uiState.value.liveRefresh
        if (pauseSerial) serial.prepareForExportAndDiscard()
        return try {
            if (twoPort) TouchstoneExporter.formatS2p(sweep) else TouchstoneExporter.formatS1p(sweep)
        } finally {
            if (wasLive) serial.resumeAfterExport()
        }
    }

    fun exportPendingTouchstone(
        uri: Uri,
        sweep: SweepData? = latestSweepData,
        pauseSerial: Boolean = false
    ): Result<Unit> = runCatching {
        val targetSweep = checkNotNull(sweep) { "No sweep data available to export" }
        val twoPort = pendingTouchstoneTwoPort ?: false
        val text = formatTouchstone(targetSweep, twoPort, pauseSerial = pauseSerial)
        SafTouchstoneExporter.writeToUri(context, uri, text)
        log("Exported ${SafTouchstoneExporter.suggestedFileName(twoPort)} to $uri")
        updateState { copy(statusMessage = "Touchstone exported") }
    }.onFailure { err ->
        log("Touchstone export failed: ${err.message}")
        updateState { copy(statusMessage = "Touchstone export failed") }
    }.also {
        pendingTouchstoneTwoPort = null
    }

    private fun readCommandOutput(cmd: String, budgetMs: Long = 2500L): String {
        serial.sendCommand(cmd)
        val out = StringBuilder()
        val buf = ByteArray(1024)
        val deadline = nowMs() + budgetMs
        while (nowMs() < deadline) {
            val n = serial.readChunk(buf, timeoutMs = 100)
            if (n > 0) {
                out.append(String(buf, 0, n, Charsets.US_ASCII))
                if (out.contains("ch>")) break
            }
        }
        return out.toString()
    }

    private fun startReaderLoop() {
        if (readerJob?.isActive == true) return
        rxBuffer.reset()
        readerJob = readerScope.launch {
            val chunk = ByteArray(4096)
            while (isActive && serial.isSessionOpen()) {
                val state = _uiState.value.connectionState
                if (state == ConnectionState.READING_SWEEP) {
                    yield()
                    continue
                }
                if (state != ConnectionState.CONNECTED && state != ConnectionState.LOADING_SCREEN) {
                    break
                }

                val readCount = try {
                    serial.readChunk(chunk, timeoutMs = 50)
                } catch (ex: IOException) {
                    withContext(Dispatchers.Main) {
                        log("Serial read error: ${ex.message}")
                        onUsbDetached()
                    }
                    break
                }

                if (readCount <= 0) {
                    yield()
                    continue
                }

                rxBuffer.write(chunk, 0, readCount)
                drainCaptureFrames()
            }
        }
    }

    private fun stopReaderLoop() {
        readerJob?.cancel()
        readerJob = null
        rxBuffer.reset()
    }

    private suspend fun drainCaptureFrames() {
        var data = rxBuffer.toByteArray()
        val hBytes = DisplayModel.H.byteCount
        val h4Bytes = DisplayModel.H4.byteCount

        while (data.size >= hBytes) {
            val detected = if (data.size >= h4Bytes) DisplayModel.H4 else DisplayModel.H
            val frameBytes = detected.byteCount
            val modelChanged = protocolEngine.ensureModel(detected)
            val model = protocolEngine.applyCaptureFrame(data, offset = 0)

            val remaining = data.copyOfRange(frameBytes, data.size)
            val resyncOffset = protocolEngine.findResyncOffset(remaining)
            data = if (resyncOffset != null && resyncOffset > 0) {
                protocolEngine.resyncCount += 1
                remaining.copyOfRange(resyncOffset, remaining.size)
            } else {
                remaining
            }

            val pixels = protocolEngine.framebufferArgb.copyOf()
            withContext(Dispatchers.Main) {
                syncBitmapDimensions(model.width, model.height)
                framebufferBitmap.setPixels(pixels, 0, model.width, 0, 0, model.width, model.height)
                updateState { copy(frameSeq = frameSeq + 1L) }
                updateState { copy(frameSeq = frameSeq + 1L) }
                if (modelChanged) {
                    log("Detected display model ${model.name} (${model.width}x${model.height})")
                }
            }
        }

        rxBuffer.reset()
        if (data.isNotEmpty()) {
            rxBuffer.write(data)
        }
    }

    private fun syncBitmapDimensions(width: Int, height: Int) {
        val current = framebufferBitmap
        if (current.width != width || current.height != height) {
            val replacement = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            framebufferBitmap = replacement
            current.recycle()
        }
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