package com.nanovnape.companion.serial

/**
 * Transport-agnostic CDC-ACM contract so Android USB serial adapters and
 * JVM/instrumented tests share identical framing and lifecycle rules (FR-01..FR-05, FR-08, FR-21, FR-22).
 */
data class UsbSerialDeviceInfo(
    val deviceId: Int,
    val deviceName: String,
    val vendorId: Int,
    val productId: Int,
    val driverName: String
)

enum class ConnectionState {
    NOT_CONNECTED,
    CHOOSING_PORT,
    OPENING,
    LOADING_SCREEN,
    CONNECTED,
    PORT_BUSY,
    READING_SWEEP,
    UNPLUGGED
}

interface SerialPortSession {
    val isOpen: Boolean
    fun write(bytes: ByteArray): Int
    fun read(buffer: ByteArray, timeoutMs: Int): Int
    fun discardInputBuffer()
    fun close()
}

interface SerialPortProvider {
    fun listDevices(includeAllPorts: Boolean): List<UsbSerialDeviceInfo>
    fun openPort(device: UsbSerialDeviceInfo, baudRate: Int = 115200): SerialPortSession
}

class NanoVnaSerialController(
    private val provider: SerialPortProvider,
    private val sleepMs: (Long) -> Unit = { Thread.sleep(it) },
    private val onStateChanged: (ConnectionState) -> Unit = {},
    private val onLog: (String) -> Unit = {}
) {
    companion object {
        const val NANOVNA_VID = 0x0483
        const val NANOVNA_PID = 0x5740
        const val BAUD_RATE = 115200
        const val CAPTURE_RETRY_TIMEOUT_MS = 2500L
        const val DISCONNECT_REFRESH_SETTLE_MS = 120L
        const val EXPORT_PAUSE_SETTLE_MS = 300L
    }

    private var session: SerialPortSession? = null
    private var state: ConnectionState = ConnectionState.NOT_CONNECTED

    fun currentState(): ConnectionState = state

    fun isSessionOpen(): Boolean = session?.isOpen == true

    fun readChunk(buffer: ByteArray, timeoutMs: Int = 50): Int {
        val port = session ?: return -1
        if (!port.isOpen) return -1
        return port.read(buffer, timeoutMs)
    }

    fun enumerateDevices(includeAllPorts: Boolean = false): List<UsbSerialDeviceInfo> {
        val all = provider.listDevices(includeAllPorts = true)
        return if (includeAllPorts) {
            all
        } else {
            all.filter { it.vendorId == NANOVNA_VID && it.productId == NANOVNA_PID }
        }
    }

    fun connect(device: UsbSerialDeviceInfo): Boolean {
        setState(ConnectionState.OPENING)
        return try {
            val port = provider.openPort(device, BAUD_RATE)
            session = port
            setState(ConnectionState.LOADING_SCREEN)
            // FR-04: Empty line terminator followed by capture
            sendCommand("\r\ncapture\r")
            setState(ConnectionState.CONNECTED)
            true
        } catch (ex: IllegalStateException) {
            setState(ConnectionState.PORT_BUSY)
            onLog("Port busy: ${ex.message}")
            false
        } catch (ex: Exception) {
            setState(ConnectionState.NOT_CONNECTED)
            onLog("Connect failed: ${ex.message}")
            false
        }
    }

    fun retryCaptureIfTimedOut(elapsedSinceCaptureMs: Long) {
        if (state == ConnectionState.LOADING_SCREEN && elapsedSinceCaptureMs >= CAPTURE_RETRY_TIMEOUT_MS) {
            onLog("Capture timeout (${elapsedSinceCaptureMs}ms); resending capture")
            sendCommand("capture\r")
        }
    }

    fun enableLiveRefresh() {
        if (state == ConnectionState.CONNECTED) {
            sendCommand("refresh on\r")
        }
    }

    fun prepareForExportAndDiscard(): Boolean {
        val port = session ?: return false
        setState(ConnectionState.READING_SWEEP)
        sendCommand("refresh off\r")
        sleepMs(EXPORT_PAUSE_SETTLE_MS)
        port.discardInputBuffer()
        return true
    }

    fun resumeAfterExport() {
        if (session?.isOpen == true) {
            sendCommand("capture\r")
            sendCommand("refresh on\r")
            setState(ConnectionState.CONNECTED)
        }
    }

    fun handleUnexpectedUnplug() {
        runCatching { session?.close() }
        session = null
        setState(ConnectionState.UNPLUGGED)
        onLog("USB device detached")
    }

    fun disconnect() {
        val port = session
        if (port != null && port.isOpen) {
            // FR-21: Send refresh off and wait 120 ms before closing
            runCatching { sendCommand("refresh off\r") }
            sleepMs(DISCONNECT_REFRESH_SETTLE_MS)
            runCatching { port.close() }
        }
        session = null
        setState(ConnectionState.NOT_CONNECTED)
    }

    fun sendCommand(cmd: String): Boolean {
        val port = session ?: return false
        if (!port.isOpen) {
            handleUnexpectedUnplug()
            return false
        }
        return try {
            val bytes = cmd.toByteArray(Charsets.US_ASCII)
            port.write(bytes) > 0
        } catch (_: Exception) {
            handleUnexpectedUnplug()
            false
        }
    }

    private fun setState(newState: ConnectionState) {
        state = newState
        onStateChanged(newState)
    }
}