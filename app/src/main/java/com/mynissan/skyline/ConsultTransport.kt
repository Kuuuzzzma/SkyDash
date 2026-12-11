package com.mynissan.skyline

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Build
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import com.hoho.android.usbserial.util.SerialInputOutputManager
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream

/**
 * ЯДРО СВЯЗИ USB FTDI / NISSAN CONSULT I.
 * Проверено на ЭБУ 28U10 (Skyline R33 RB25DET).
 * Фиксированный позиционный список 16 регистров из ConsultManager.FIXED_REGS.
 */
object ConsultTransport {
    private var ioJob: Job? = null
    private var activePort: UsbSerialPort? = null
    private var ioManager: SerialInputOutputManager? = null
    private val inbox = ByteArrayOutputStream()
    private val ioLock = Object()

    @Volatile var pauseStreamForService = false
    @Volatile var pendingActiveCmd: ByteArray? = null

    fun startLoop(
        context: Context,
        isDemoProvider: () -> Boolean,
        onDemoTick: suspend () -> Unit,
        onDisconnected: (String) -> Unit,
        onFrameReceived: (ecuId: String, tcuId: String?, regs: IntArray, frame: ByteArray) -> Unit
    ) {
        if (ioJob?.isActive == true) return
        ConsultDebugLog.add("SYS", "Запуск ядра USB Consult (Android SDK " + Build.VERSION.SDK_INT + ")")

        ioJob = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val usb = context.getSystemService(Context.USB_SERVICE) as UsbManager
            var askedDeviceId: Int? = null
            var lastNoDevLogged = false

            while (isActive) {
                if (isDemoProvider()) {
                    onDemoTick()
                    continue
                }

                val allDevices = usb.deviceList.values.toList()
                val driver = UsbSerialProber.getDefaultProber().findAllDrivers(usb).firstOrNull()
                if (driver == null) {
                    askedDeviceId = null
                    if (!lastNoDevLogged) {
                        val devInfo = if (allDevices.isEmpty()) "0 устройств на шине OTG"
                        else allDevices.joinToString { "VID=" + it.vendorId + " PID=" + it.productId + " (" + (it.productName ?: "USB") + ")" }
                        ConsultDebugLog.add("USB", "Драйвер не найден. Найдено: " + devInfo)
                        lastNoDevLogged = true
                    }
                    onDisconnected("Подключите USB Consult (14-pin)")
                    delay(1500)
                    continue
                }
                lastNoDevLogged = false

                if (!usb.hasPermission(driver.device)) {
                    onDisconnected("Нажмите ОК в окне доступа к USB...")
                    if (askedDeviceId != driver.device.deviceId) {
                        askedDeviceId = driver.device.deviceId
                        ConsultDebugLog.add(
                            "USB",
                            "Запрос разрешения Android для " + (driver.device.productName ?: "FTDI") +
                                    " (VID=" + driver.device.vendorId + ", PID=" + driver.device.productId + ")"
                        )
                        val flags = if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
                        val intent = Intent("com.mynissan.skyline.USB_PERM").apply {
                            setPackage(context.packageName)
                        }
                        val pi = PendingIntent.getBroadcast(context, 0, intent, flags)
                        usb.requestPermission(driver.device, pi)
                    }
                    delay(1000)
                    continue
                }

                if (askedDeviceId != null) {
                    ConsultDebugLog.add("USB", "Разрешение USB получено!")
                    askedDeviceId = null
                }

                val conn = usb.openDevice(driver.device)
                if (conn == null) {
                    ConsultDebugLog.add("ERR", "usb.openDevice вернул null (порт занят?)")
                    delay(1500)
                    continue
                }

                val port = driver.ports.first()
                try {
                    port.open(conn)
                    port.setParameters(9600, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
                    runCatching { port.dtr = true; port.rts = true }
                    Thread.sleep(250)
                    ConsultDebugLog.add("USB", "Порт открыт: " + driver.javaClass.simpleName + " (9600 8N1, DTR=1, RTS=1)")
                    activePort = port
                    ioManager = SerialInputOutputManager(port, object : SerialInputOutputManager.Listener {
                        override fun onNewData(data: ByteArray) {
                            synchronized(ioLock) { inbox.write(data) }
                        }
                        override fun onRunError(e: Exception) {
                            ConsultDebugLog.add("ERR", "Ошибка потока чтения USB: " + (e.message ?: "unknown"))
                        }
                    }).also { it.readTimeout = 0; it.start() }

                    runSession(port, isDemoProvider, onDisconnected, onFrameReceived)
                } catch (e: Exception) {
                    ConsultDebugLog.add("ERR", "Исключение порта: " + (e.message ?: e.toString()))
                    onDisconnected("Ошибка порта: ${e.message}")
                } finally {
                    runCatching { ioManager?.stop() }
                    runCatching { port.close() }
                    activePort = null
                    ioManager = null
                }
                delay(1000)
            }
        }
    }

    private suspend fun runSession(
        port: UsbSerialPort,
        isDemoProvider: () -> Boolean,
        onDisconnected: (String) -> Unit,
        onFrameReceived: (ecuId: String, tcuId: String?, regs: IntArray, frame: ByteArray) -> Unit
    ) {
        val prof = CarProfileStore.profile.value
        val tryAt = !prof.isManual && prof.chassis != "R32" && prof.chassis != "R33"
        val tcuPart = if (tryAt) initTarget(port, 0xEA) else null

        val ecuPart = initTarget(port, 0xEF)
        if (ecuPart == null) {
            onDisconnected("ЭБУ Nissan не отвечает (включите зажигание)")
            delay(2000)
            return
        }

        // Фиксированный проверенный список регистров — поток не перестраивается динамически
        val currentRegs = ConsultManager.FIXED_REGS
        var firstSuccessLogged = false
        var wasPaused = false
        startStream(port, currentRegs, logPacket = true)

        while (!isDemoProvider()) {
            if (pauseStreamForService) {
                wasPaused = true
                delay(80)
                continue
            }
            if (wasPaused) {
                wasPaused = false
                initTarget(port, 0xEF)
                startStream(port, currentRegs, logPacket = false)
            }

            val cmd = pendingActiveCmd
            if (cmd != null) {
                pendingActiveCmd = null
                stopStream(port)
                ConsultDebugLog.add("TX-TEST", ConsultDebugLog.hex(cmd))
                runCatching {
                    port.write(cmd, 600)
                    Thread.sleep(80)
                }
                startStream(port, currentRegs, logPacket = false)
            }

            val frame = readLatestFrame(currentRegs.size, 900, logTimeout = true)
            if (frame == null) {
                if (pauseStreamForService) continue
                stopStream(port)
                onDisconnected("Потеря связи Consult I...")
                break
            }

            if (!firstSuccessLogged) {
                ConsultDebugLog.add("OK", "Поток " + currentRegs.size + " рег. запущен! Кадр=" + ConsultDebugLog.hex(frame))
                firstSuccessLogged = true
            }

            onFrameReceived(ecuPart, tcuPart, currentRegs, frame)
            delay(25)
        }
    }

    suspend fun <T> executeServiceCommand(block: suspend (UsbSerialPort) -> T): T? {
        val port = activePort ?: return null
        pauseStreamForService = true
        delay(80)
        return try {
            stopStream(port)
            block(port)
        } finally {
            pauseStreamForService = false
        }
    }

    fun initTarget(port: UsbSerialPort, dest: Int): String? {
        stopStream(port)
        synchronized(ioLock) { inbox.reset() }
        val initCmd = byteArrayOf(0xFF.toByte(), 0xFF.toByte(), dest.toByte())
        ConsultDebugLog.add("INIT", "Запрос блока 0x%02X -> TX: ".format(dest) + ConsultDebugLog.hex(initCmd))
        port.write(initCmd, 800)
        val deadline = System.currentTimeMillis() + 1000
        var ok = false
        var lastBuf = ByteArray(0)
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
            lastBuf = synchronized(ioLock) { inbox.toByteArray() }
            if (lastBuf.any { it == 0x10.toByte() }) {
                ok = true
                break
            }
        }
        ConsultDebugLog.add("INIT", "Ответ на 0x%02X (ok=".format(dest) + ok + ") <- RX: " + ConsultDebugLog.hex(lastBuf))
        if (!ok) return null

        synchronized(ioLock) { inbox.reset() }
        val idCmd = byteArrayOf(0xD0.toByte(), 0xF0.toByte())
        port.write(idCmd, 500)
        Thread.sleep(150)
        val idBuf = synchronized(ioLock) { inbox.toByteArray() }
        ConsultDebugLog.add("ID", "Номер блока 0x%02X <- RX: ".format(dest) + ConsultDebugLog.hex(idBuf))
        stopStream(port)
        val hdrIdx = idBuf.indexOfFirst { it == 0xFF.toByte() }
        if (hdrIdx >= 0 && idBuf.size >= hdrIdx + 24) {
            val partBytes = idBuf.copyOfRange(hdrIdx + 19, hdrIdx + 24)
            val ascii = String(partBytes, Charsets.US_ASCII).filter { it.isLetterOrDigit() }
            if (ascii.length >= 4) return ascii
        }
        return if (dest == 0xEA) "RE4R-TCU" else if (dest == 0xDC) "AUTO-AC" else "NISSAN-RB"
    }
    fun startStream(port: UsbSerialPort, regs: IntArray, logPacket: Boolean = false) {
        synchronized(ioLock) { inbox.reset() }
        // Посылаем пары [0x5A, reg] с паузой 8–10 мс между парами, затем финальный 0xF0.
        val pairCmd = ByteArray(2)
        val sb = StringBuilder()
        for ((i, r) in regs.withIndex()) {
            pairCmd[0] = 0x5A.toByte()
            pairCmd[1] = r.toByte()
            port.write(pairCmd, 200)
            Thread.sleep(9)
            if (logPacket) sb.append(String.format("%02X%02X ", pairCmd[0], pairCmd[1]))
        }
        val endCmd = byteArrayOf(0xF0.toByte())
        port.write(endCmd, 200)
        if (logPacket) {
            sb.append("F0")
            ConsultDebugLog.add("TX", "Запрос " + regs.size + " рег.: " + sb.toString().trim())
        }
    }
    fun stopStream(port: UsbSerialPort) {
        runCatching {
            port.write(byteArrayOf(0x30.toByte()), 250)
            Thread.sleep(45)
            port.purgeHwBuffers(true, true)
        }
        synchronized(ioLock) { inbox.reset() }
    }
    fun readLatestFrame(expectedLen: Int, timeoutMs: Long, logTimeout: Boolean = false): ByteArray? {
        val deadline = System.currentTimeMillis() + timeoutMs
        var lastBuf = ByteArray(0)
        while (System.currentTimeMillis() < deadline) {
            if (pauseStreamForService) return null
            Thread.sleep(15)
            lastBuf = synchronized(ioLock) { inbox.toByteArray() }
            var latest: ByteArray? = null
            var i = 0
            while (i <= lastBuf.size - (2 + expectedLen)) {
                if (lastBuf[i] == 0xFF.toByte() && (lastBuf[i + 1].toInt() and 0xFF) == expectedLen) {
                    latest = lastBuf.copyOfRange(i + 2, i + 2 + expectedLen)
                    i += 2 + expectedLen
                } else i++
            }
            if (latest != null) {
                synchronized(ioLock) { if (inbox.size() > 512) inbox.reset() }
                return latest
            }
        }
        if (logTimeout && !pauseStreamForService) {
            ConsultDebugLog.add("TIMEOUT", "Ждали кадр len=" + expectedLen + ", но получили (" + lastBuf.size + " байт): " + ConsultDebugLog.hex(lastBuf))
        }
        return null
    }
    fun sendRawAndRead(port: UsbSerialPort, cmd: ByteArray, waitMs: Long = 280): ByteArray {
        synchronized(ioLock) { inbox.reset() }
        port.write(cmd, 800)
        Thread.sleep(waitMs)
        return synchronized(ioLock) { inbox.toByteArray() }
    }
}