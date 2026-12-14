package com.mynissan.skyline

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Build
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import kotlin.math.min

/**
 * Single-owner transport + protocol session manager.
 * ONLY the ioJob coroutine reads/writes the active link. No other thread touches it.
 * SerialInputOutputManager is NOT used; all reads are synchronous read(buf, timeout).
 */
object ConsultTransport {
    private var ioJob: Job? = null

    // Loop parameters kept so the settings screen can force a clean reconnect
    // (e.g. after switching USB <-> Bluetooth or changing the protocol).
    private var loopContext: Context? = null
    private var loopIsDemo: (() -> Boolean)? = null
    private var loopDemoTick: (suspend () -> Unit)? = null
    private var loopOnStatus: ((String) -> Unit)? = null
    private var loopOnDisconnected: ((String) -> Unit)? = null
    private var loopOnFrame: ((String, String?, IntArray, ByteArray) -> Unit)? = null
    @Volatile private var restarting = false

    @Volatile private var activeLink: ByteStreamTransport? = null
    @Volatile private var activeProtoLabel: String = ""
    @Volatile var pauseStreamForService = false
    @Volatile var pendingActiveCmd: ByteArray? = null

    // Service request executed exclusively by owner coroutine between frames.
    private data class ServiceRequest<T>(
        val block: suspend (ServiceCtx) -> T,
        val deferred: CompletableDeferred<T?>
    )
    @Volatile private var pendingService: ServiceRequest<Any?>? = null

    fun activeProtocolLabel(): String = activeProtoLabel

    fun startLoop(
        context: Context,
        isDemoProvider: () -> Boolean,
        onDemoTick: suspend () -> Unit,
        onStatus: (String) -> Unit,
        onDisconnected: (String) -> Unit,
        onFrameReceived: (ecuId: String, tcuId: String?, regs: IntArray, frame: ByteArray) -> Unit
    ) {
        loopContext = context.applicationContext
        loopIsDemo = isDemoProvider
        loopDemoTick = onDemoTick
        loopOnStatus = onStatus
        loopOnDisconnected = onDisconnected
        loopOnFrame = onFrameReceived
        if (ioJob?.isActive == true) return
        ConsultDebugLog.add("SYS", "Запуск ядра связи (USB + Bluetooth, SDK " + Build.VERSION.SDK_INT + ")")

        ioJob = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val usb = context.getSystemService(Context.USB_SERVICE) as UsbManager
            var askedUsbDeviceId: Int? = null
            var lastEnumSignature: String? = null
            var lastNoDriverSignature: String? = null

            while (isActive) {
                if (isDemoProvider()) {
                    onDemoTick()
                    continue
                }

                val cfg = ConnectionStore.config.value
                val wantUsb = cfg.mode == ConnectionMode.AUTO || cfg.mode == ConnectionMode.USB_ONLY
                val wantBt = cfg.mode == ConnectionMode.AUTO || cfg.mode == ConnectionMode.BLUETOOTH_ONLY

                var usbLink: UsbSerialTransport? = null
                if (wantUsb) {
                    val allDevices = usb.deviceList.values.toList()
                    if (allDevices.isEmpty()) {
                        val sig = "none"
                        if (lastEnumSignature != sig) {
                            if (cfg.mode == ConnectionMode.USB_ONLY) {
                                ConsultDebugLog.add("USB", "USB OTG: устройств на шине нет (0)")
                            }
                            lastEnumSignature = sig
                        }
                    } else {
                        val desc = allDevices.joinToString(" | ") { UsbTransportFactory.describeDevice(it) }
                        if (lastEnumSignature != desc) {
                            ConsultDebugLog.add("USB", "USB OTG устройства (" + allDevices.size + "): " + desc)
                            lastEnumSignature = desc
                        }
                        val driver = UsbTransportFactory.pickDriver(usb)
                        if (driver == null) {
                            if (lastNoDriverSignature != desc) {
                                ConsultDebugLog.add("USB", "Драйвер не распознан, но устройства есть: " + desc)
                                lastNoDriverSignature = desc
                            }
                        } else {
                            lastNoDriverSignature = null
                            if (!usb.hasPermission(driver.device)) {
                                onStatus("Нажмите ОК для доступа к USB...")
                                if (askedUsbDeviceId != driver.device.deviceId) {
                                    askedUsbDeviceId = driver.device.deviceId
                                    ConsultDebugLog.add("USB", "Запрос USB-разрешения: " + UsbTransportFactory.describeDevice(driver.device))
                                    val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
                                    val intent = Intent("com.mynissan.skyline.USB_PERM").apply { setPackage(context.packageName) }
                                    val pi = PendingIntent.getBroadcast(context, 0, intent, flags)
                                    usb.requestPermission(driver.device, pi)
                                }
                            } else {
                                askedUsbDeviceId = null
                                val conn = usb.openDevice(driver.device)
                                if (conn == null) {
                                    ConsultDebugLog.add("ERR", "usb.openDevice вернул null (порт занят драйвером/системой)")
                                } else {
                                    val port = driver.ports.firstOrNull()
                                    if (port == null) {
                                        ConsultDebugLog.add("ERR", "У USB-драйвера нет портов")
                                        runCatching { conn.close() }
                                    } else {
                                        val link = UsbSerialTransport(port, conn, driver.javaClass.simpleName + " USB")
                                        usbLink = link
                                        runCatching {
                                            link.open()
                                            link.setBaud(9600)
                                            link.setDtrRts(true, true)
                                            Thread.sleep(250)
                                            link.purge()
                                            ConsultDebugLog.add("USB", "Порт открыт: " + link.name + " (9600 8N1, DTR=1, RTS=1)")
                                        }.onFailure { e ->
                                            ConsultDebugLog.add("ERR", "Ошибка открытия USB: " + (e.message ?: e.toString()))
                                            runCatching { link.close() }
                                            usbLink = null
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                var btLink: BluetoothSppTransport? = null
                if (usbLink == null && wantBt) {
                    val mac = cfg.btDeviceMac.trim()
                    if (mac.isEmpty()) {
                        if (cfg.mode == ConnectionMode.BLUETOOTH_ONLY) {
                            onStatus("Выберите Bluetooth-устройство в настройках")
                            delay(1500); continue
                        }
                    } else if (!hasBtConnectPermission(context)) {
                        onStatus("Нужно разрешение Bluetooth")
                        ConsultDebugLog.add("BT", "Нет разрешения BLUETOOTH_CONNECT/BLUETOOTH")
                        delay(1500); continue
                    } else {
                        val name = cfg.btDeviceName.ifBlank { mac }
                        val link = BluetoothSppTransport(context, mac, "BT $name")
                        runCatching {
                            onStatus("Подключение к Bluetooth $name...")
                            ConsultDebugLog.add("BT", "Подключение SPP к $name ($mac)")
                            link.open()
                            Thread.sleep(200)
                            link.purge()
                            btLink = link
                            ConsultDebugLog.add("BT", "Bluetooth SPP подключён: $name")
                        }.onFailure { e ->
                            ConsultDebugLog.add("ERR", "Bluetooth ошибка: " + (e.message ?: e.toString()))
                            runCatching { link.close() }
                        }
                    }
                }

                val link = usbLink ?: btLink
                if (link == null) {
                    onDisconnected(if (wantUsb) "Подключите USB Consult / выберите Bluetooth" else "Выберите Bluetooth-устройство")
                    delay(1500)
                    continue
                }

                activeLink = link
                try {
                    runSessionOwner(link, cfg.protocol, isDemoProvider, onStatus, onDisconnected, onFrameReceived)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ConsultDebugLog.add("ERR", "Сессия связи: " + (e.message ?: e.toString()))
                    onDisconnected("Ошибка связи: ${e.message}")
                } finally {
                    runCatching { link.close() }
                    if (activeLink === link) activeLink = null
                    activeProtoLabel = ""
                    // fail any pending service
                    pendingService?.deferred?.complete(null)
                    pendingService = null
                }
                delay(1000)
            }
        }
    }

    /**
     * Полный перезапуск канала связи: закрывает текущий порт/сокет и заново
     * запускает owner-цикл с новыми настройками (канал/протокол/BT-устройство).
     */
    fun reconnect() {
        val ctx = loopContext ?: return
        val isDemo = loopIsDemo ?: return
        val demoTick = loopDemoTick ?: return
        val onStatus = loopOnStatus ?: return
        val onDisconnected = loopOnDisconnected ?: return
        val onFrame = loopOnFrame ?: return
        if (restarting) return
        restarting = true
        ConsultDebugLog.add("SYS", "Переподключение канала по запросу настроек...")
        pendingService?.deferred?.complete(null)
        pendingService = null
        pauseStreamForService = false
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val old = ioJob
            runCatching { old?.cancelAndJoin() }
            ioJob = null
            runCatching { startLoop(ctx, isDemo, demoTick, onStatus, onDisconnected, onFrame) }
                .onFailure { ConsultDebugLog.add("ERR", "Перезапуск связи: " + (it.message ?: it.toString())) }
            restarting = false
        }
    }

    private fun hasBtConnectPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= 31) {
            context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else true
    }

    private suspend fun runSessionOwner(
        link: ByteStreamTransport,
        forced: ProtocolMode,
        isDemoProvider: () -> Boolean,
        onStatus: (String) -> Unit,
        onDisconnected: (String) -> Unit,
        onFrameReceived: (ecuId: String, tcuId: String?, regs: IntArray, frame: ByteArray) -> Unit
    ) {
        val proto = detectProtocol(link, forced, onStatus)
        if (proto == null && link.isUsb) {
            // Медленный беспроводной мост может грузиться дольше первого
            // 10-секундного бюджета. Не закрывая порт (без дёрганья DTR/RTS),
            // даём детектору второй шанс после короткой паузы.
            ConsultDebugLog.add("USB", "Детект не удался — повторный проход БЕЗ закрытия порта (мост мог ещё грузиться)")
            delay(1000)
            val retry = detectProtocol(link, forced, onStatus)
            if (retry != null) {
                startDetectedSession(link, retry, isDemoProvider, onStatus, onDisconnected, onFrameReceived)
                return
            }
        }
        if (proto == null) {
            onDisconnected("ЭБУ не отвечает (проверьте зажигание/адаптер)")
            ConsultDebugLog.add("ERR", "Протокол не определён. Проверьте кабель/зажигание/настройки протокола.")
            delay(2500)
            return
        }
        startDetectedSession(link, proto, isDemoProvider, onStatus, onDisconnected, onFrameReceived)
    }

    private suspend fun startDetectedSession(
        link: ByteStreamTransport,
        proto: DetectedProto,
        isDemoProvider: () -> Boolean,
        onStatus: (String) -> Unit,
        onDisconnected: (String) -> Unit,
        onFrameReceived: (ecuId: String, tcuId: String?, regs: IntArray, frame: ByteArray) -> Unit
    ) {
        activeProtoLabel = proto.label
        ConsultDebugLog.add("OK", "Протокол: ${proto.label}")
        onStatus("Подключено: ${proto.label}")

        when (proto.kind) {
            ProtoKind.CONSULT1 -> runConsult1Session(link, proto, isDemoProvider, onStatus, onDisconnected, onFrameReceived)
            ProtoKind.ELM_OBD2, ProtoKind.ELM_CONSULT3_CAN, ProtoKind.ELM_CONSULT2_DDL2 ->
                runElmSession(link, proto, isDemoProvider, onStatus, onDisconnected, onFrameReceived)
            ProtoKind.DDL2_DIRECT -> runDdl2DirectSession(link, proto, isDemoProvider, onStatus, onDisconnected, onFrameReceived)
        }
    }

    // ---------------- protocol detection ----------------
    private enum class ProtoKind { CONSULT1, ELM_OBD2, ELM_CONSULT3_CAN, ELM_CONSULT2_DDL2, DDL2_DIRECT }
    private data class DetectedProto(val kind: ProtoKind, val label: String, val ecuId: String = "ECU", val tcuId: String? = null)

    private fun linkLabel(link: ByteStreamTransport): String = if (link.isUsb) "USB" else "BT"

    private fun detectProtocol(link: ByteStreamTransport, forced: ProtocolMode, onStatus: ((String) -> Unit)? = null): DetectedProto? {
        return when (forced) {
            ProtocolMode.CONSULT_I -> detectConsult1(link, onStatus)?.let { it.copy(label = "${linkLabel(link)} • Consult I (${it.ecuId})") }
            ProtocolMode.OBD2_ELM327 -> detectElm(link, prefer = ProtoKind.ELM_OBD2)
            ProtocolMode.CONSULT_III_CAN -> detectElm(link, prefer = ProtoKind.ELM_CONSULT3_CAN)
            ProtocolMode.CONSULT_II_DDL2 -> detectElm(link, prefer = ProtoKind.ELM_CONSULT2_DDL2) ?: if (link.isUsb) detectDdl2Direct(link) else null
            ProtocolMode.AUTO -> {
                detectConsult1(link, onStatus)?.let { return it.copy(label = "${linkLabel(link)} • Consult I (${it.ecuId})") }
                detectElm(link, prefer = null)?.let { return it }
                if (link.isUsb) detectDdl2Direct(link)?.let { return it }
                null
            }
        }
    }

    // ---------------- Consult I init with hold-port retry ----------------
    // Медленный мост (CP2102 + ESP32 Wi-Fi): при открытии USB-порта линии
    // DTR/RTS перезагружают ESP32, мост загружается и поднимает канал ~6 секунд.
    // Поэтому при таймауте ответа на FF FF EF порт НЕ закрываем и НЕ
    // переоткрываем (иначе адаптер уходит в бесконечный ребут), а удерживаем
    // порт открытым и повторяем запрос инициализации каждые ~900 мс в течение
    // 10 секунд. Проводным кабелям FTDI/CH340 это ничем не мешает: они
    // отвечают с первой же попытки.
    private const val CONSULT1_INIT_BUDGET_MS = 10_000L
    private const val CONSULT1_INIT_ATTEMPT_MS = 750
    private const val CONSULT1_INIT_RETRY_DELAY_MS = 150L

    private fun consult1InitWithRetry(
        link: ByteStreamTransport,
        dest: Int,
        onStatus: ((String) -> Unit)? = null,
        budgetMs: Long = CONSULT1_INIT_BUDGET_MS
    ): String? {
        val started = System.currentTimeMillis()
        var attempt = 0
        while (System.currentTimeMillis() - started < budgetMs) {
            attempt++
            val id = consult1InitTarget(link, dest, answerWaitMs = CONSULT1_INIT_ATTEMPT_MS)
            if (id != null) {
                if (attempt > 1) {
                    ConsultDebugLog.add("OK", "Блок 0x%02X ответил с попытки %d (порт удержан открытым)".format(dest, attempt))
                }
                return id
            }
            onStatus?.invoke("Инициализация Consult I (0x%02X): попытка %d, порт удерживается открытым...".format(dest, attempt))
            ConsultDebugLog.add("INIT", "Блок 0x%02X молчит, повтор FF FF %02X через %d мс (порт НЕ закрывается)".format(dest, dest, CONSULT1_INIT_RETRY_DELAY_MS))
            Thread.sleep(CONSULT1_INIT_RETRY_DELAY_MS)
        }
        return null
    }

    private fun detectConsult1(link: ByteStreamTransport, onStatus: ((String) -> Unit)? = null): DetectedProto? {
        return try {
            if (link.isUsb) { link.setBaud(9600); link.setDtrRts(true, true); Thread.sleep(120) }
            link.purge()
            // Медленный USB-мост: держим порт открытым и повторяем FF FF EF до 10 с.
            // Для Bluetooth ограничиваем бюджет 3 с, чтобы ELM327/BT не тормозил
            // автоопределение протокола (при forced CONSULT_I бюджет всегда 10 с).
            val budget = if (link.isUsb) CONSULT1_INIT_BUDGET_MS else 3_000L
            val ecuId = consult1InitWithRetry(link, 0xEF, onStatus, budgetMs = budget) ?: return null
            // Best-effort TCU probe (only if ECU already answered), then re-init ECU.
            val tcuId = runCatching { consult1InitTarget(link, 0xEA) }.getOrNull()
            runCatching { consult1InitTarget(link, 0xEF) }
            DetectedProto(ProtoKind.CONSULT1, "${linkLabel(link)} • Consult I ($ecuId)", ecuId = ecuId, tcuId = tcuId)
        } catch (e: Exception) {
            ConsultDebugLog.add("ERR", "Consult I probe: " + (e.message ?: e.toString()))
            null
        }
    }
    // ---------------- Consult I primitives (owner thread only) ----------------
    // Накопитель RX для потока: живёт между вызовами чтения, чтобы не терять
    // хвост кадра при разрыве чтения по таймауту. Доступ — только из owner-цикла.
    private val rxAcc = ByteArrayOutputStream()

    private fun resetRx() {
        runCatching { rxAcc.reset() }
    }

    private fun consult1StopStream(link: ByteStreamTransport) {
        resetRx()
        runCatching {
            link.write(byteArrayOf(0x30), 250)
            Thread.sleep(45)
            link.purge()
        }
    }

    private fun consult1ReadSome(link: ByteStreamTransport, timeoutMs: Int, maxBytes: Int = 256): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(128)
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val n = link.read(buf, 60)
            if (n > 0) {
                out.write(buf, 0, min(n, maxBytes - out.size()))
                if (out.size() >= maxBytes) break
                val drainEnd = System.currentTimeMillis() + 40
                while (System.currentTimeMillis() < drainEnd && out.size() < maxBytes) {
                    val m = link.read(buf, 12)
                    if (m > 0) out.write(buf, 0, min(m, maxBytes - out.size())) else break
                    if (System.currentTimeMillis() >= deadline) break
                }
            }
        }
        return out.toByteArray()
    }

    private fun consult1InitTarget(link: ByteStreamTransport, dest: Int, answerWaitMs: Int = 1000): String? {
        consult1StopStream(link)
        link.purge()
        val initCmd = byteArrayOf(0xFF.toByte(), 0xFF.toByte(), dest.toByte())
        ConsultDebugLog.add("INIT", "Запрос блока 0x%02X -> TX: ".format(dest) + ConsultDebugLog.hex(initCmd))
        link.write(initCmd, 800)
        val deadline = System.currentTimeMillis() + answerWaitMs
        var ok = false
        var lastBuf = ByteArray(0)
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(15)
            val chunk = consult1ReadSome(link, 60)
            if (chunk.isNotEmpty()) {
                lastBuf = lastBuf + chunk
                if (lastBuf.any { it == 0x10.toByte() }) { ok = true; break }
            }
        }
        ConsultDebugLog.add("INIT", "Ответ на 0x%02X (ok=".format(dest) + ok + ") <- RX: " + ConsultDebugLog.hex(lastBuf))
        if (!ok) return null

        link.purge()
        val idCmd = byteArrayOf(0xD0.toByte(), 0xF0.toByte())
        link.write(idCmd, 500)
        Thread.sleep(150)
        // Мост с пингом 110–250 мс: увеличенные окна чтения, чтобы не терять
        // хвост ответа D0 F0 при разрыве по таймауту.
        Thread.sleep(150)
        val idBuf = consult1ReadSome(link, 450)
        ConsultDebugLog.add("ID", "Номер блока 0x%02X <- RX: ".format(dest) + ConsultDebugLog.hex(idBuf))
        consult1StopStream(link)
        val hdrIdx = idBuf.indexOfFirst { it == 0xFF.toByte() }
        if (hdrIdx >= 0 && idBuf.size >= hdrIdx + 24) {
            val partBytes = idBuf.copyOfRange(hdrIdx + 19, hdrIdx + 24)
            val ascii = String(partBytes, Charsets.US_ASCII).filter { it.isLetterOrDigit() || it == '-' }
            if (ascii.length >= 4) return ascii
        }
        return when (dest) {
            0xEA -> "RE4R-TCU"
            0xDC -> "AUTO-AC"
            else -> "NISSAN-RB"
        }
    }

    private fun consult1StartStream(link: ByteStreamTransport, regs: IntArray, logPacket: Boolean = false) {
        link.purge()
        val pairCmd = ByteArray(2)
        val sb = StringBuilder()
        for (r in regs) {
            pairCmd[0] = 0x5A
            pairCmd[1] = r.toByte()
            link.write(pairCmd, 200)
            Thread.sleep(9)
            if (logPacket) sb.append(String.format("%02X%02X ", pairCmd[0], pairCmd[1]))
        }
        link.write(byteArrayOf(0xF0.toByte()), 200)
        if (logPacket) ConsultDebugLog.add("TX", "Запрос " + regs.size + " рег.: " + sb.toString().trim() + " F0")
    }

    private fun consult1ReadFrame(link: ByteStreamTransport, expectedLen: Int, timeoutMs: Long, logTimeout: Boolean = false): ByteArray? {
        val deadline = System.currentTimeMillis() + timeoutMs
        val buf = ByteArray(256)
        while (System.currentTimeMillis() < deadline) {
            if (pauseStreamForService) return null
            val n = link.read(buf, 60)
            if (n > 0) {
                rxAcc.write(buf, 0, n)
                val bytes = rxAcc.toByteArray()
                var i = 0
                var latest: ByteArray? = null
                var latestEnd = 0
                while (i <= bytes.size - (2 + expectedLen)) {
                    if (bytes[i] == 0xFF.toByte() && (bytes[i + 1].toInt() and 0xFF) == expectedLen) {
                        latest = bytes.copyOfRange(i + 2, i + 2 + expectedLen)
                        latestEnd = i + 2 + expectedLen
                        i = latestEnd
                    } else i++
                }
                if (latest != null) {
                    // Хвост после последнего полного кадра сохраняем до следующего чтения.
                    resetRx()
                    if (latestEnd < bytes.size) rxAcc.write(bytes, latestEnd, bytes.size - latestEnd)
                    return latest
                }
                if (bytes.size > 4096) {
                    val keep = bytes.copyOfRange(bytes.size - 512, bytes.size)
                    resetRx(); rxAcc.write(keep)
                }
            }
        }
        if (logTimeout && !pauseStreamForService) {
            val bytes = rxAcc.toByteArray()
            ConsultDebugLog.add("TIMEOUT", "Ждали кадр len=" + expectedLen + ", получили (" + bytes.size + " байт): " + ConsultDebugLog.hex(bytes))
        }
        return null
    }

    private fun consult1SendRawAndRead(link: ByteStreamTransport, cmd: ByteArray, waitMs: Long = 280): ByteArray {
        resetRx()
        link.purge()
        link.write(cmd, 800)
        Thread.sleep(waitMs)
        return consult1ReadSome(link, 300, 1024)
    }
    // ---------------- Consult I session ----------------

    private suspend fun runConsult1Session(
        link: ByteStreamTransport,
        proto: DetectedProto,
        isDemoProvider: () -> Boolean,
        onStatus: (String) -> Unit,
        onDisconnected: (String) -> Unit,
        onFrameReceived: (ecuId: String, tcuId: String?, regs: IntArray, frame: ByteArray) -> Unit
    ) {
        var ecuPart = proto.ecuId
        val tcuPart = proto.tcuId
        val currentRegs = ConsultManager.FIXED_REGS
        var firstSuccessLogged = false
        var wasPaused = false
        var consecutiveTimeouts = 0

        // Медленный мост (CP2102 + ESP32 Wi-Fi, ~6 с загрузка, пинг 110–250 мс):
        // при таймауте инициализации порт НЕ закрываем и НЕ переоткрываем —
        // DTR/RTS перезагружали бы ESP32 в бесконечный цикл. Держим порт
        // открытым и повторяем FF FF EF каждые ~900 мс в течение 10 секунд.
        val inited = consult1InitWithRetry(link, 0xEF, onStatus)
        if (inited == null) {
            onDisconnected("ЭБУ Nissan не отвечает (включите зажигание)")
            ConsultDebugLog.add("ERR", "Consult I: ЭБУ не ответил за 10 с повторов FF FF EF (порт закрыт после бюджета ожидания)")
            delay(1500)
            return
        }
        ecuPart = inited
        activeProtoLabel = "${linkLabel(link)} • Consult I ($ecuPart)"
        consult1StartStream(link, currentRegs, logPacket = true)

        while (!isDemoProvider()) {
            // Execute pending service command exclusively
            val svc = pendingService
            if (svc != null) {
                pendingService = null
                try {
                    consult1StopStream(link)
                    val res = (svc.block as suspend (ServiceCtx) -> Any?)(ServiceCtx(link, activeProtoLabel))
                    (svc.deferred as CompletableDeferred<Any?>).complete(res)
                } catch (e: Exception) {
                    ConsultDebugLog.add("ERR", "Service cmd: " + (e.message ?: e.toString()))
                    (svc.deferred as CompletableDeferred<Any?>).complete(null)
                } finally {
                    pauseStreamForService = false
                }
                // Re-init ECU and restart stream
                consult1InitTarget(link, 0xEF)
                consult1StartStream(link, currentRegs, logPacket = false)
                wasPaused = false
                continue
            }

            if (pauseStreamForService) {
                wasPaused = true
                delay(40)
                continue
            }
            if (wasPaused) {
                wasPaused = false
                consult1InitTarget(link, 0xEF)
                consult1StartStream(link, currentRegs, logPacket = false)
            }

            val cmd = pendingActiveCmd
            if (cmd != null) {
                pendingActiveCmd = null
                consult1StopStream(link)
                ConsultDebugLog.add("TX-TEST", ConsultDebugLog.hex(cmd))
                runCatching { link.write(cmd, 600); Thread.sleep(80) }
                consult1StartStream(link, currentRegs, logPacket = false)
            }

            // Мост с RTT 110–250 мс: окно ожидания кадра расширено с 900 до
            // 1500 мс (минимум 350–500 мс на чистое чтение + запас на RTT моста).
            val frame = consult1ReadFrame(link, currentRegs.size, 1500, logTimeout = true)
            if (frame == null) {
                if (pauseStreamForService) continue
                consecutiveTimeouts++
                ConsultDebugLog.add("WARN", "Нет кадра Consult I (подряд $consecutiveTimeouts из 3)")
                if (consecutiveTimeouts < 3) {
                    // Короткий сбой на шине (помеха, нестабильное питание) —
                    // переинициализируем ЭБУ и продолжаем поток БЕЗ закрытия
                    // порта и полного реконнекта (не дёргаем DTR/RTS).
                    runCatching {
                        consult1StopStream(link)
                        if (consult1InitWithRetry(link, 0xEF, onStatus, budgetMs = 4000) != null) {
                            consult1StartStream(link, currentRegs, logPacket = false)
                        }
                    }
                    continue
                }
                consult1StopStream(link)
                onDisconnected("Потеря связи Consult I...")
                return
            }
            consecutiveTimeouts = 0
            if (!firstSuccessLogged) {
                ConsultDebugLog.add("OK", "Поток " + currentRegs.size + " рег. запущен! Кадр=" + ConsultDebugLog.hex(frame))
                onStatus("Поток Consult I активен: $ecuPart")
                firstSuccessLogged = true
            }
            onFrameReceived(ecuPart, tcuPart, currentRegs, frame)
            delay(20)
        }
    }
    // ---------------- ELM / OBD2 session ----------------

    private fun detectElm(link: ByteStreamTransport, prefer: ProtoKind?): DetectedProto? {
        return try {
            val rates = if (link.isUsb) listOf(38400, 9600, 115200, 57600) else listOf(38400)
            for (baud in rates) {
                if (link.isUsb) runCatching { link.setBaud(baud); link.setDtrRts(true, true); Thread.sleep(120); link.purge() }
                val resp = elmCmd(link, "ATZ", 1200)
                if (!(resp.contains("ELM327") || resp.contains("ELM320") || resp.contains("OBD") || resp.isNotEmpty())) continue
                elmCmd(link, "ATE0", 400)
                elmCmd(link, "ATL0", 400)
                elmCmd(link, "ATS0", 400)
                elmCmd(link, "ATH1", 400)
                elmCmd(link, "ATSP0", 500)
                val probe0100 = elmCmd(link, "0100", 1200)
                val hasObd = probe0100.contains("41 00") || probe0100.contains("4100")

                val canOk = if (prefer == ProtoKind.ELM_CONSULT3_CAN || (prefer == null && hasObd)) {
                    elmCmd(link, "ATSP6", 400)
                    elmCmd(link, "ATSH7E0", 400)
                    val r = elmCmd(link, "010C", 900)
                    r.contains("41 0C") || r.contains("410C")
                } else false
                if (canOk && (prefer == null || prefer == ProtoKind.ELM_CONSULT3_CAN || prefer == ProtoKind.ELM_OBD2)) {
                    return DetectedProto(ProtoKind.ELM_CONSULT3_CAN, "${linkLabel(link)} • Consult III (CAN/ELM327)", ecuId = "NISSAN-CAN")
                }

                val kOk = if (prefer == ProtoKind.ELM_CONSULT2_DDL2 || prefer == null) {
                    elmCmd(link, "ATSP5", 400)
                    elmCmd(link, "ATAT1", 300)
                    elmCmd(link, "ATSH8110F1", 500)
                    elmCmd(link, "ATIIA10", 400)
                    val r = elmCmd(link, "2101", 1000)
                    r.contains("61 01") || r.contains("6101") || (r.contains("61") && !r.contains("NO DATA"))
                } else false
                if (kOk) {
                    return DetectedProto(ProtoKind.ELM_CONSULT2_DDL2, "${linkLabel(link)} • Consult II (DDL2/ELM)", ecuId = "NISSAN-DDL2")
                }

                elmCmd(link, "ATSP0", 500)
                elmCmd(link, "ATH1", 300)
                val r2 = elmCmd(link, "0100", 1200)
                val hasObd2 = r2.contains("41 00") || r2.contains("4100") || hasObd
                if (hasObd2 || prefer == ProtoKind.ELM_OBD2) {
                    val dp = elmCmd(link, "ATDPN", 500).trim()
                    val protoName = when {
                        dp.contains("6") || dp.contains("7") || dp.contains("8") || dp.contains("9") -> "CAN"
                        dp.contains("3") || dp.contains("4") || dp.contains("5") -> "K-Line"
                        else -> "AUTO"
                    }
                    return DetectedProto(ProtoKind.ELM_OBD2, "${linkLabel(link)} • OBD-II ($protoName/ELM327)", ecuId = "OBD-II")
                }
            }
            null
        } catch (e: Exception) {
            ConsultDebugLog.add("ERR", "ELM probe: " + (e.message ?: e.toString()))
            null
        }
    }

    private fun elmCmd(link: ByteStreamTransport, cmd: String, timeoutMs: Int): String {
        runCatching { link.purge() }
        link.write((cmd + "\r").toByteArray(Charsets.US_ASCII), 800)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(256)
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val n = link.read(buf, 60)
            if (n > 0) {
                out.write(buf, 0, n)
                val s = out.toString(Charsets.US_ASCII.name())
                if (s.contains(">")) break
            }
        }
        val raw = out.toString(Charsets.US_ASCII.name()).replace("\r", " ").replace("\n", " ").replace(">", " ").trim()
        ConsultDebugLog.add("ELM", cmd + " -> " + raw.take(140))
        return raw.uppercase()
    }

    private fun elmBytes(resp: String): List<Int> {
        val tokens = resp.uppercase().split(" ", "\t", "\r", "\n").map { it.trim() }
            .filter { it.length in 1..2 && it.all { c -> c in '0'..'9' || c in 'A'..'F' } }
        return tokens.mapNotNull { runCatching { it.toInt(16) }.getOrNull() }
    }
    private suspend fun runElmSession(
        link: ByteStreamTransport,
        proto: DetectedProto,
        isDemoProvider: () -> Boolean,
        onStatus: (String) -> Unit,
        onDisconnected: (String) -> Unit,
        onFrameReceived: (ecuId: String, tcuId: String?, regs: IntArray, frame: ByteArray) -> Unit
    ) {
        val currentRegs = ConsultManager.FIXED_REGS
        var okCount = 0
        var failCount = 0
        var restoreProtocol = false
        onStatus("Подключено: ${proto.label}")
        while (!isDemoProvider()) {
            // service commands
            val svc = pendingService
            if (svc != null) {
                pendingService = null
                try {
                    val res = (svc.block as suspend (ServiceCtx) -> Any?)(ServiceCtx(link, activeProtoLabel))
                    (svc.deferred as CompletableDeferred<Any?>).complete(res)
                    restoreProtocol = true
                } catch (e: Exception) {
                    ConsultDebugLog.add("ERR", "ELM service: " + (e.message ?: e.toString()))
                    (svc.deferred as CompletableDeferred<Any?>).complete(null)
                } finally { pauseStreamForService = false }
                continue
            }
            if (pauseStreamForService) { delay(60); continue }

            if (restoreProtocol) {
                restoreProtocol = false
                // Сервисные команды (DTC) меняют ATSP/ATSH — возвращаем настройки
                // обнаруженного протокола, иначе поток данных перестанет читаться.
                applyElmProtocol(link, proto.kind)
            }

            val snap = try { readObdSnapshot(link) } catch (e: Exception) { ConsultDebugLog.add("ERR", "ELM read: " + (e.message ?: e.toString())); null }
            if (snap == null) {
                failCount++
                if (failCount >= 8) { onDisconnected("Потеря связи ${proto.label}..."); return }
                delay(250); continue
            }
            failCount = 0
            okCount++
            val frame = buildSyntheticFrame(snap)
            if (okCount == 1) ConsultDebugLog.add("OK", "ELM поток запущен (${proto.label})")
            onFrameReceived(proto.ecuId, null, currentRegs, frame)
            delay(120)
        }
    }

    private fun applyElmProtocol(link: ByteStreamTransport, kind: ProtoKind) {
        runCatching {
            when (kind) {
                ProtoKind.ELM_CONSULT3_CAN -> {
                    elmCmd(link, "ATSP6", 400)
                    elmCmd(link, "ATH1", 300)
                    elmCmd(link, "ATSH7E0", 400)
                }
                ProtoKind.ELM_CONSULT2_DDL2 -> {
                    elmCmd(link, "ATSP5", 400)
                    elmCmd(link, "ATH1", 300)
                    elmCmd(link, "ATIIA10", 300)
                    elmCmd(link, "ATSH8110F1", 400)
                }
                else -> {
                    elmCmd(link, "ATSP0", 400)
                    elmCmd(link, "ATH1", 300)
                }
            }
        }
    }

    private data class ObdSnap(
        val rpm: Int? = null,
        val speedKmh: Int? = null,
        val coolantC: Int? = null,
        val mafGs: Float? = null,
        val tpsPct: Float? = null,
        val mapKpa: Int? = null,
        val timingDeg: Float? = null,
        val iatC: Int? = null,
        val fuelTrimShort: Float? = null,
        val fuelTrimLong: Float? = null,
        val batteryV: Float? = null
    )

    private fun readObdSnapshot(link: ByteStreamTransport): ObdSnap? {
        fun pid(cmd: String, timeoutMs: Int = 450): List<Int> = elmBytes(elmCmd(link, cmd, timeoutMs))
        fun findResp(bytes: List<Int>, mode: Int, pid: Int): List<Int>? {
            for (i in 0 until bytes.size - 2) {
                val b = bytes[i]
                if (b == (mode + 0x40) && bytes[i + 1] == pid) return bytes.drop(i + 2)
            }
            return null
        }
        // RPM/скорость — обязательные «маркерные» PID. Если оба молчат,
        // не тратим десятки секунд на остальные запросы, а быстро уходим на реконнект.
        val rRpm = findResp(pid("010C", 700), 0x01, 0x0C)
        val rpm = rRpm?.let { if (it.size >= 2) ((it[0] * 256 + it[1]) / 4) else null }
        val rSpd = findResp(pid("010D", 700), 0x01, 0x0D)
        val speed = rSpd?.firstOrNull()
        if (rpm == null && speed == null) return null

        val rClt = findResp(pid("0105"), 0x01, 0x05)
        val clt = rClt?.firstOrNull()?.minus(40)
        val rMaf = findResp(pid("0110"), 0x01, 0x10)
        val maf = rMaf?.let { if (it.size >= 2) ((it[0] * 256 + it[1]) / 100f) else null }
        val rTps = findResp(pid("0111"), 0x01, 0x11)
        val tps = rTps?.firstOrNull()?.let { it * 100f / 255f }
        val rMap = findResp(pid("010B"), 0x01, 0x0B)
        val map = rMap?.firstOrNull()
        val rTim = findResp(pid("010E"), 0x01, 0x0E)
        val timing = rTim?.firstOrNull()?.let { (it / 2f) - 64f }
        val rIat = findResp(pid("010F"), 0x01, 0x0F)
        val iat = rIat?.firstOrNull()?.minus(40)
        val rStft = findResp(pid("0106"), 0x01, 0x06)
        val stft = rStft?.firstOrNull()?.let { (it - 128) * 100f / 128f }
        val rLtft = findResp(pid("0107"), 0x01, 0x07)
        val ltft = rLtft?.firstOrNull()?.let { (it - 128) * 100f / 128f }
        val bAtrv = elmCmd(link, "ATRV", 500)
        val volts = Regex("""(\d{1,2}[\.,]\d{1,2})\s*V""").find(bAtrv.uppercase())?.groupValues?.getOrNull(1)?.replace(',', '.')?.toFloatOrNull()

        return ObdSnap(rpm=rpm, speedKmh=speed, coolantC=clt, mafGs=maf, tpsPct=tps, mapKpa=map, timingDeg=timing, iatC=iat, fuelTrimShort=stft, fuelTrimLong=ltft, batteryV=volts)
    }

    private fun buildSyntheticFrame(s: ObdSnap): ByteArray {
        val out = ByteArray(ConsultManager.FIXED_REGS.size)
        fun set(i: Int, v: Int) { if (i in out.indices) out[i] = (v.coerceIn(0, 255)).toByte() }
        fun set16(hi: Int, lo: Int, v: Int) { val vv = v.coerceIn(0, 65535); set(hi, (vv shr 8) and 0xFF); set(lo, vv and 0xFF) }
        val rpm = s.rpm ?: 0
        set16(0, 1, (rpm / 12.5f).toInt())
        val mafGs = s.mafGs ?: 0f
        val norm = kotlin.math.sqrt((mafGs / 12.5f).coerceAtLeast(0f))
        val mafV = (norm + 0.4f).coerceIn(0f, 5.1f)
        set16(2, 3, (mafV / 0.005f).toInt())
        set(4, ((s.coolantC ?: 0) + 50).coerceIn(0, 255))
        set(5, 50)
        set(6, ((s.speedKmh ?: 0) / 2).coerceIn(0, 255))
        val battV = s.batteryV ?: 0f
        set(7, (battV / 0.08f).toInt().coerceIn(0, 255))
        val tpsPct = s.tpsPct ?: 0f
        val tpsV = (0.44f + (tpsPct / 100f) * (4.2f - 0.44f)).coerceIn(0f, 5.0f)
        set(8, (tpsV / 0.02f).toInt().coerceIn(0, 255))
        set(9, if (tpsPct < 2f) 0x02 else 0x00)
        val injMs = if (rpm > 200 && mafGs > 0f) ((mafGs / (rpm / 120f + 0.1f)) * 0.8f).coerceIn(0.8f, 20f) else 0f
        set16(10, 11, (injMs / 0.01f).toInt())
        val timing = s.timingDeg ?: 15f
        set(12, (110 - timing).toInt().coerceIn(0, 255))
        set(13, 70)
        val trim = ((s.fuelTrimShort ?: 0f) + (s.fuelTrimLong ?: 0f)).coerceIn(-25f, 25f)
        set(14, (100 + trim).toInt().coerceIn(0, 255))
        set(15, if (rpm > 0) 0x02 else 0x00)
        return out
    }

    // ---------------- Direct DDL2 (USB K-line) session ----------------
    private fun detectDdl2Direct(link: ByteStreamTransport): DetectedProto? {
        if (!link.isUsb) return null
        return try {
            ConsultDebugLog.add("DDL2", "Пробуем прямой K-Line DDL2 (10400 бод, fast init)...")
            link.setBaud(10400)
            link.setDtrRts(true, true)
            Thread.sleep(100)
            runCatching { link.setBreak(true); Thread.sleep(25); link.setBreak(false); Thread.sleep(25) }
            link.purge()
            val req = byteArrayOf(0x81.toByte(), 0x10, 0xFC.toByte(), 0x01, 0x81.toByte(), 0xF1.toByte())
            link.write(req, 500)
            val resp = consult1ReadSome(link, 700)
            ConsultDebugLog.add("DDL2", "Fast-init ответ: " + ConsultDebugLog.hex(resp))
            if (isDdl2Answer(resp)) return DetectedProto(ProtoKind.DDL2_DIRECT, "${linkLabel(link)} • Consult II (DDL2 direct)", ecuId = "DDL2")

            // Резерв: 5-baud init (адрес 0x33 на 5 бод, затем 10400 и ждём 0x55/эхо).
            ConsultDebugLog.add("DDL2", "Fast-init не ответил, пробуем 5-baud init (адрес 0x10)...")
            runCatching {
                link.setBaud(5)
                Thread.sleep(60)
                link.write(byteArrayOf(0x33), 400)
                Thread.sleep(250)
                link.setBaud(10400)
                Thread.sleep(120)
            }
            link.purge()
            val slowResp = consult1ReadSome(link, 600)
            ConsultDebugLog.add("DDL2", "5-baud ответ: " + ConsultDebugLog.hex(slowResp))
            if (slowResp.any { it == 0x55.toByte() } || isDdl2Answer(slowResp)) {
                DetectedProto(ProtoKind.DDL2_DIRECT, "${linkLabel(link)} • Consult II (DDL2 direct)", ecuId = "DDL2")
            } else null
        } catch (e: Exception) {
            ConsultDebugLog.add("ERR", "DDL2 probe: " + (e.message ?: e.toString()))
            null
        }
    }

    /** Отличаем реальный ответ ЭБУ от простого эха запроса (K-Line адаптеры часто эхуют). */
    private fun isDdl2Answer(resp: ByteArray): Boolean {
        if (resp.size < 3) return false
        // Эхо запроса 81 10 FC 01 81 F1 (или его части) — не считаем ответом.
        val echo = byteArrayOf(0x81.toByte(), 0x10, 0xFC.toByte(), 0x01, 0x81.toByte(), 0xF1.toByte())
        val looksLikeEcho = resp.size <= echo.size && resp.indices.all { resp[it] == echo[it] }
        if (looksLikeEcho) return false
        // Валидный ответ KWP: заголовок 0x8x (0x80..0x8F) и ненулевые данные.
        val first = resp[0].toInt() and 0xFF
        return (first in 0x80..0x8F) || resp.any { it == 0x7F.toByte() }
    }

    private suspend fun runDdl2DirectSession(
        link: ByteStreamTransport,
        proto: DetectedProto,
        isDemoProvider: () -> Boolean,
        onStatus: (String) -> Unit,
        onDisconnected: (String) -> Unit,
        onFrameReceived: (ecuId: String, tcuId: String?, regs: IntArray, frame: ByteArray) -> Unit
    ) {
        onStatus("Подключено: ${proto.label} (ограниченный режим)")
        ConsultDebugLog.add("DDL2", "Прямой DDL2 подключён. Базовый режим активен; полная карта DDL2 зависит от ECU.")
        val regs = ConsultManager.FIXED_REGS
        var fail = 0
        while (!isDemoProvider()) {
            val svc = pendingService
            if (svc != null) {
                pendingService = null
                try { (svc.deferred as CompletableDeferred<Any?>).complete((svc.block as suspend (ServiceCtx)->Any?)(ServiceCtx(link, activeProtoLabel))) }
                catch (e: Exception) { (svc.deferred as CompletableDeferred<Any?>).complete(null) }
                finally { pauseStreamForService = false }
                continue
            }
            if (pauseStreamForService) { delay(60); continue }
            // keepalive: request a frame (best-effort)
            val req = byteArrayOf(0x81.toByte(), 0x10, 0xFC.toByte(), 0x01, 0x81.toByte(), 0xF1.toByte())
            val resp = runCatching { consult1SendRawAndRead(link, req, 200) }.getOrDefault(ByteArray(0))
            if (resp.isEmpty()) fail++ else fail = 0
            if (fail >= 10) { onDisconnected("Потеря связи DDL2..."); return }
            onFrameReceived(proto.ecuId, null, regs, ByteArray(regs.size))
            delay(400)
        }
    }

    // ---------------- service commands API ----------------

    class ServiceCtx(val link: ByteStreamTransport, val protocolLabel: String) {
        fun isConsult1(): Boolean = protocolLabel.contains("Consult I", ignoreCase = true)
        fun isElm(): Boolean = protocolLabel.contains("ELM", ignoreCase = true) || protocolLabel.contains("OBD", ignoreCase = true) || protocolLabel.contains("CAN", ignoreCase = true) || protocolLabel.contains("DDL2/ELM", ignoreCase = true)
    }

    suspend fun <T> executeServiceCommand(block: suspend (ServiceCtx) -> T): T? {
        val link = activeLink ?: return null
        val d = CompletableDeferred<T?>()
        @Suppress("UNCHECKED_CAST")
        pendingService = ServiceRequest(block as suspend (ServiceCtx) -> Any?, d as CompletableDeferred<Any?>)
        pauseStreamForService = true
        return try {
            // Длинные операции (чтение ROM, дампы) занимают десятки секунд,
            // поэтому таймаут заведомо большой: он нужен только как страховка.
            withTimeout(180_000) { d.await() }
        } catch (_: Exception) {
            pendingService = null
            pauseStreamForService = false
            null
        }
    }

    // Consult-I helpers (must be called from inside executeServiceCommand block = owner context)
    fun svcConsult1InitTarget(ctx: ServiceCtx, dest: Int): String? = consult1InitTarget(ctx.link, dest)
    fun svcConsult1StartStream(ctx: ServiceCtx, regs: IntArray, log: Boolean = false) = consult1StartStream(ctx.link, regs, log)
    fun svcConsult1ReadFrame(ctx: ServiceCtx, expectedLen: Int, timeoutMs: Long, logTimeout: Boolean = false): ByteArray? = consult1ReadFrame(ctx.link, expectedLen, timeoutMs, logTimeout)
    fun svcConsult1Stop(ctx: ServiceCtx) = consult1StopStream(ctx.link)
    fun svcConsult1SendRawAndRead(ctx: ServiceCtx, cmd: ByteArray, waitMs: Long = 280): ByteArray = consult1SendRawAndRead(ctx.link, cmd, waitMs)

    // ELM helpers
    fun svcElmCmd(ctx: ServiceCtx, cmd: String, timeoutMs: Int = 900): String = elmCmd(ctx.link, cmd, timeoutMs)
    fun svcElmBytes(resp: String): List<Int> = elmBytes(resp)
}
