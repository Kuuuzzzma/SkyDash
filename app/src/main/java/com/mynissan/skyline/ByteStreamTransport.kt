package com.mynissan.skyline

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Build
import com.hoho.android.usbserial.driver.CdcAcmSerialDriver
import com.hoho.android.usbserial.driver.Ch34xSerialDriver
import com.hoho.android.usbserial.driver.Cp21xxSerialDriver
import com.hoho.android.usbserial.driver.FtdiSerialDriver
import com.hoho.android.usbserial.driver.ProbeTable
import com.hoho.android.usbserial.driver.ProlificSerialDriver
import com.hoho.android.usbserial.driver.SerialTimeoutException
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import kotlin.concurrent.thread

interface ByteStreamTransport : Closeable {
    val name: String
    val isUsb: Boolean
    fun open()
    fun setBaud(baud: Int)
    fun setDtrRts(dtr: Boolean, rts: Boolean) {}
    fun setBreak(enabled: Boolean) {}
    fun write(bytes: ByteArray, timeoutMs: Int = 800)
    fun read(buf: ByteArray, timeoutMs: Int): Int
    fun purge()
    fun readAvailable(maxBytes: Int = 512, timeoutMs: Int = 250): ByteArray {
        val buf = ByteArray(maxBytes)
        val out = java.io.ByteArrayOutputStream()
        val deadline = System.currentTimeMillis() + timeoutMs.coerceAtLeast(1)
        while (System.currentTimeMillis() < deadline) {
            val n = runCatching { read(buf, 50) }.getOrDefault(0)
            if (n > 0) {
                out.write(buf, 0, n)
                // brief drain window
                val drainUntil = System.currentTimeMillis() + 30
                while (System.currentTimeMillis() < drainUntil) {
                    val m = runCatching { read(buf, 15) }.getOrDefault(0)
                    if (m > 0) out.write(buf, 0, m) else break
                }
                break
            }
        }
        return out.toByteArray()
    }
    override fun close()
}

class UsbSerialTransport(
    private val port: UsbSerialPort,
    private val connection: android.hardware.usb.UsbDeviceConnection,
    override val name: String
) : ByteStreamTransport {
    override val isUsb: Boolean = true

    override fun open() {
        port.open(connection)
    }

    override fun setBaud(baud: Int) {
        port.setParameters(baud, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
    }

    override fun setDtrRts(dtr: Boolean, rts: Boolean) {
        runCatching { port.setDTR(dtr); port.setRTS(rts) }
    }

    override fun setBreak(enabled: Boolean) {
        runCatching { port.setBreak(enabled) }
    }

    override fun write(bytes: ByteArray, timeoutMs: Int) {
        port.write(bytes, timeoutMs)
    }

    override fun read(buf: ByteArray, timeoutMs: Int): Int = try {
        port.read(buf, timeoutMs)
    } catch (e: SerialTimeoutException) {
        0
    } catch (e: Exception) {
        // Some drivers report timeouts with a generic IOException; treat as no-data.
        val msg = (e.message ?: "").lowercase()
        if (msg.contains("timeout") || msg.contains("timed out") || msg.contains("no data")) 0 else throw e
    }

    override fun purge() {
        runCatching { port.purgeHwBuffers(true, true) }
    }

    override fun close() {
        runCatching { port.close() }
        runCatching { connection.close() }
    }

    fun rawPort(): UsbSerialPort = port
}

class BluetoothSppTransport(
    private val context: Context,
    private val mac: String,
    override val name: String
) : ByteStreamTransport {
    companion object {
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

        @SuppressLint("MissingPermission")
        fun listPairedDevices(context: Context): List<Pair<String, String>> {
            val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return emptyList()
            val adapter = mgr.adapter ?: return emptyList()
            return runCatching {
                adapter.bondedDevices
                    ?.map { d -> (d.name?.takeIf { it.isNotBlank() } ?: "Bluetooth") to (d.address ?: "") }
                    ?.filter { it.second.isNotBlank() }
                    ?.sortedBy { it.first.lowercase() }
                    ?: emptyList()
            }.getOrDefault(emptyList())
        }
    }

    override val isUsb: Boolean = false
    private var socket: BluetoothSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null

    @SuppressLint("MissingPermission")
    override fun open() {
        val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            ?: throw IOException("Bluetooth не поддерживается")
        val adapter = mgr.adapter ?: throw IOException("Bluetooth адаптер отсутствует")
        if (!adapter.isEnabled) throw IOException("Bluetooth выключен на устройстве")
        val dev = runCatching { adapter.getRemoteDevice(mac) }.getOrNull()
            ?: throw IOException("Bluetooth устройство не найдено: $mac")
        runCatching { adapter.cancelDiscovery() }
        val s = runCatching { dev.createRfcommSocketToServiceRecord(SPP_UUID) }
            .getOrElse { dev.createInsecureRfcommSocketToServiceRecord(SPP_UUID) }
        socket = s
        try {
            s.connect()
            input = s.inputStream
            output = s.outputStream
        } catch (e: IOException) {
            // Часть дешёвых ELM327/HC-05 клонов не принимает secure RFCOMM —
            // пробуем небезопасный сокет (стандартная практика для SPP-адаптеров).
            runCatching { s.close() }
            val s2 = dev.createInsecureRfcommSocketToServiceRecord(SPP_UUID)
            socket = s2
            s2.connect()
            input = s2.inputStream
            output = s2.outputStream
        }
    }

    override fun setBaud(baud: Int) { /* N/A for SPP */ }

    override fun write(bytes: ByteArray, timeoutMs: Int) {
        val os = output ?: throw IOException("Bluetooth сокет не открыт")
        os.write(bytes)
        os.flush()
    }

    override fun read(buf: ByteArray, timeoutMs: Int): Int {
        val ins = input ?: throw IOException("Bluetooth сокет не открыт")
        val deadline = System.currentTimeMillis() + timeoutMs.coerceAtLeast(1)
        while (System.currentTimeMillis() < deadline) {
            val avail = runCatching { ins.available() }.getOrDefault(0)
            if (avail > 0) return ins.read(buf, 0, minOf(buf.size, avail))
            Thread.sleep(10)
        }
        return 0
    }

    override fun purge() {
        val ins = input ?: return
        runCatching {
            while (ins.available() > 0) {
                val skipBuf = ByteArray(256)
                val n = ins.read(skipBuf, 0, minOf(skipBuf.size, ins.available()))
                if (n <= 0) break
            }
        }
    }

    override fun close() {
        runCatching { input?.close() }
        runCatching { output?.close() }
        runCatching { socket?.close() }
        input = null; output = null; socket = null
    }
}

object UsbTransportFactory {
    fun buildProber(): UsbSerialProber {
        val table = ProbeTable()
        // FTDI
        table.addProduct(0x0403, 0x6001, FtdiSerialDriver::class.java)
        table.addProduct(0x0403, 0x6010, FtdiSerialDriver::class.java)
        table.addProduct(0x0403, 0x6011, FtdiSerialDriver::class.java)
        table.addProduct(0x0403, 0x6014, FtdiSerialDriver::class.java)
        table.addProduct(0x0403, 0x6015, FtdiSerialDriver::class.java)
        table.addProduct(0x0403, 0x0000, FtdiSerialDriver::class.java)
        table.addProduct(0x0403, 0xFA00, FtdiSerialDriver::class.java)
        table.addProduct(0x0403, 0xFA01, FtdiSerialDriver::class.java)
        table.addProduct(0x0403, 0xFA02, FtdiSerialDriver::class.java)
        table.addProduct(0x0403, 0xFA03, FtdiSerialDriver::class.java)
        table.addProduct(0x0403, 0xFA04, FtdiSerialDriver::class.java)
        table.addProduct(0x0403, 0xFA05, FtdiSerialDriver::class.java)
        // CH340/341
        table.addProduct(0x1A86, 0x7523, Ch34xSerialDriver::class.java)
        table.addProduct(0x1A86, 0x5523, Ch34xSerialDriver::class.java)
        table.addProduct(0x1A86, 0x55D4, Ch34xSerialDriver::class.java)
        // CP210x
        table.addProduct(0x10C4, 0xEA60, Cp21xxSerialDriver::class.java)
        table.addProduct(0x10C4, 0xEA70, Cp21xxSerialDriver::class.java)
        // Prolific
        table.addProduct(0x067B, 0x2303, ProlificSerialDriver::class.java)
        table.addProduct(0x067B, 0x23A3, ProlificSerialDriver::class.java)
        // Some ELM327 USB clones enumerate as CDC ACM
        table.addProduct(0x1A86, 0x0483, CdcAcmSerialDriver::class.java)
        table.addProduct(0x0483, 0x5740, CdcAcmSerialDriver::class.java)
        // Fall back to default mappings too
        return UsbSerialProber(table)
    }

    fun describeDevice(d: android.hardware.usb.UsbDevice): String {
        val name = runCatching { d.productName }.getOrNull() ?: "USB"
        return "VID=%04X PID=%04X class=%d (%s)".format(d.vendorId, d.productId, d.deviceClass, name)
    }

    fun pickDriver(usbManager: android.hardware.usb.UsbManager): UsbSerialDriver? {
        val all = usbManager.deviceList.values.toList()
        val prober = buildProber()
        val defaultProber = UsbSerialProber.getDefaultProber()

        for (d in all) {
            val fromDefault = defaultProber.probeDevice(d)
            if (fromDefault != null) return fromDefault
            val fromCustom = prober.probeDevice(d)
            if (fromCustom != null) return fromCustom
        }

        // If no probe match but a device exists, force-wrap common cases.
        val knownVendors = setOf(0x0403, 0x1A86, 0x10C4, 0x067B, 0x0483)
        val first = all.firstOrNull { it.vendorId in knownVendors } ?: all.firstOrNull() ?: return null
        return when (first.vendorId) {
            0x0403 -> FtdiSerialDriver(first)
            0x1A86 -> Ch34xSerialDriver(first)
            0x10C4 -> Cp21xxSerialDriver(first)
            0x067B -> ProlificSerialDriver(first)
            else -> if (first.deviceClass == android.hardware.usb.UsbConstants.USB_CLASS_COMM) CdcAcmSerialDriver(first) else null
        }
    }
}
