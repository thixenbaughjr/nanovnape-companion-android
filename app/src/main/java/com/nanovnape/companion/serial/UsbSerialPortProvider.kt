package com.nanovnape.companion.serial

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import com.hoho.android.usbserial.driver.CdcAcmSerialDriver
import com.hoho.android.usbserial.driver.ProbeTable
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import java.io.IOException

/**
 * Android USB CDC-ACM adapter implementing SerialPortProvider for NanoVNA-H/H4
 * (FR-01..FR-03, FR-22).
 */
class AndroidUsbSerialPortProvider(
    private val context: Context
) : SerialPortProvider {

    private val usbManager: UsbManager =
        context.getSystemService(Context.USB_SERVICE) as UsbManager

    private val driverMap = linkedMapOf<Int, UsbSerialDriver>()

    override fun listDevices(includeAllPorts: Boolean): List<UsbSerialDeviceInfo> {
        driverMap.clear()

        val customTable = ProbeTable().apply {
            addProduct(
                NanoVnaSerialController.NANOVNA_VID,
                NanoVnaSerialController.NANOVNA_PID,
                CdcAcmSerialDriver::class.java
            )
        }
        val prober = UsbSerialProber(customTable)
        val drivers = prober.findAllDrivers(usbManager)

        val results = mutableListOf<UsbSerialDeviceInfo>()
        for (driver in drivers) {
            val device: UsbDevice = driver.device
            val matchesNano = device.vendorId == NanoVnaSerialController.NANOVNA_VID &&
                device.productId == NanoVnaSerialController.NANOVNA_PID
            if (!includeAllPorts && !matchesNano) continue

            driverMap[device.deviceId] = driver
            results += UsbSerialDeviceInfo(
                deviceId = device.deviceId,
                deviceName = device.deviceName,
                vendorId = device.vendorId,
                productId = device.productId,
                driverName = driver.javaClass.simpleName
            )
        }
        return results
    }

    override fun openPort(device: UsbSerialDeviceInfo, baudRate: Int): SerialPortSession {
        val driver = driverMap[device.deviceId]
            ?: error("USB driver not found for deviceId=${device.deviceId}; call listDevices first")

        val connection = usbManager.openDevice(driver.device)
            ?: throw IllegalStateException("USB port busy or permission denied for ${device.deviceName}")

        val port: UsbSerialPort = driver.ports.firstOrNull() ?: run {
            connection.close()
            throw IOException("No serial ports exposed by ${device.deviceName}")
        }

        return try {
            port.open(connection)
            // FR-03: 115200 8N1
            port.setParameters(
                baudRate,
                8,
                UsbSerialPort.STOPBITS_1,
                UsbSerialPort.PARITY_NONE
            )
            AndroidSerialPortSession(port, connection)
        } catch (ex: Exception) {
            runCatching { port.close() }
            runCatching { connection.close() }
            throw ex
        }
    }
}

private class AndroidSerialPortSession(
    private val port: UsbSerialPort,
    private val connection: android.hardware.usb.UsbDeviceConnection
) : SerialPortSession {

    override val isOpen: Boolean
        get() = port.isOpen

    override fun write(bytes: ByteArray): Int {
        port.write(bytes, 1000)
        return bytes.size
    }

    override fun read(buffer: ByteArray, timeoutMs: Int): Int {
        return port.read(buffer, timeoutMs)
    }

    override fun discardInputBuffer() {
        val scratch = ByteArray(4096)
        while (true) {
            val read = runCatching { port.read(scratch, 25) }.getOrDefault(0)
            if (read <= 0) break
        }
    }

    override fun close() {
        runCatching { port.close() }
        runCatching { connection.close() }
    }
}
