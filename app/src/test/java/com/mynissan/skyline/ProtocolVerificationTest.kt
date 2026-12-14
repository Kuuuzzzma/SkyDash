package com.mynissan.skyline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.min
import kotlin.jvm.functions.Function1

/**
 * Виртуальное автоматическое тестирование мультипротокольного ядра SkyDash
 * без реального железа: Consult I (DDL1), Consult II (DDL2/KWP через ELM),
 * Consult III (CAN/UDS через ELM) и стандартный OBD-II (ELM327).
 *
 * Мок-транспорт реализует синхронный ByteStreamTransport с задержкой ответа
 * 150 мс (модель Wi-Fi моста CP2102+ESP32), включая фрагментированную выдачу.
 */
class ProtocolVerificationTest {

    // ---------------- Мок-транспорт (единственный владелец шины) ----------------

    private abstract class BaseMock : ByteStreamTransport {
        override val name = "MOCK"
        override val isUsb = true
        var openCalled = false
        var closeCalled = false
        var writeCount = 0
        var latencyMs = 150L
        var maxChunk = 256

        private val pending = ArrayDeque<Pair<Long, ByteArray>>()

        protected fun schedule(data: ByteArray) {
            pending.addLast(System.currentTimeMillis() + latencyMs to data)
        }

        /** Данные, которые транспорт отдаёт «сам по себе» (поток Consult I). */
        protected abstract fun generateOnIdle(nowMs: Long): ByteArray?

        override fun open() { openCalled = true }
        override fun setBaud(baud: Int) {}
        override fun setDtrRts(dtr: Boolean, rts: Boolean) {}
        override fun close() { closeCalled = true }

        override fun read(buf: ByteArray, timeoutMs: Int): Int {
            val deadline = System.currentTimeMillis() + timeoutMs.coerceAtLeast(1)
            while (true) {
                val now = System.currentTimeMillis()
                val data: ByteArray? =
                    if (pending.isNotEmpty() && pending.first().first <= now) {
                        pending.removeFirst().second
                    } else {
                        generateOnIdle(now)
                    }
                if (data != null && data.isNotEmpty()) {
                    val n = min(min(data.size, buf.size), maxChunk)
                    System.arraycopy(data, 0, buf, 0, n)
                    if (data.size > n) pending.addFirst(now + 2L to data.copyOfRange(n, data.size))
                    return n
                }
                if (now >= deadline) return 0
                Thread.sleep(8)
            }
        }

        override fun purge() { pending.clear() }
    }

    /** Эмулятор Nissan Consult I (DDL1): init 0x10, ID-ответ, поток кадров, DTC. */
    private class Consult1Mock(val mute: Boolean = false) : BaseMock() {
        var initWrites = 0
        var streamOn = false
        private var lastFrameMs = 0L

        override fun write(bytes: ByteArray, timeoutMs: Int) {
            writeCount++
            when {
                bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFF.toByte() -> {
                    initWrites++
                    if (!mute) schedule(byteArrayOf(0x10, 0xFF.toByte(), 0xFF.toByte(), 0x6B, bytes[2]))
                }
                bytes.size == 2 && bytes[0] == 0xD0.toByte() && bytes[1] == 0xF0.toByte() -> {
                    if (!mute) schedule(ecuIdFrame())
                }
                bytes.size == 2 && bytes[0] == 0xD1.toByte() && bytes[1] == 0xF0.toByte() -> {
                    // FF <len=6> : пары (код, счётчик): 33 (O2) x2, 55 (нет ошибок) x0
                    schedule(byteArrayOf(0xFF.toByte(), 0x06, 0x33, 0x02, 0x55, 0x00, 0x00, 0x00))
                }
                bytes.size == 2 && bytes[0] == 0xC1.toByte() && bytes[1] == 0xF0.toByte() -> {
                    schedule(byteArrayOf(0xFF.toByte(), 0x01, 0x00))
                }
                bytes.size == 1 && bytes[0] == 0xF0.toByte() -> {
                    streamOn = true; lastFrameMs = 0L
                }
                bytes.size == 1 && bytes[0] == 0x30.toByte() -> {
                    streamOn = false
                }
            }
        }

        override fun generateOnIdle(nowMs: Long): ByteArray? {
            if (!streamOn || nowMs - lastFrameMs < 100) return null
            lastFrameMs = nowMs
            // Полный кадр на шине: FF 10 <16 байт данных>
            val payload = framePayload()
            val wire = ByteArray(2 + payload.size)
            wire[0] = 0xFF.toByte(); wire[1] = 0x10
            System.arraycopy(payload, 0, wire, 2, payload.size)
            return wire
        }

        /** ID-ответ ЭБУ: 26 байт, номер детали ASCII «23710» на позициях 19..24. */
        fun ecuIdFrame(): ByteArray {
            val f = ByteArray(26)
            f[0] = 0xFF.toByte(); f[1] = 0xFF.toByte(); f[2] = 0xEF.toByte()
            f[3] = 0x10; f[4] = 0x15
            f[5] = 0xFF.toByte(); f[6] = 0xFF.toByte(); f[7] = 0x6B
            System.arraycopy("23710".toByteArray(Charsets.US_ASCII), 0, f, 19, 5)
            return f
        }
    }

    /** Эмулятор ELM327: отвечает на AT-команды и OBD/UDS/KWP-запросы. */
    private class ElmMock : BaseMock() {
        val writtenCmds = mutableListOf<String>()

        override fun write(bytes: ByteArray, timeoutMs: Int) {
            writeCount++
            val cmd = String(bytes, Charsets.US_ASCII).trim().removeSuffix("\r").trim()
            if (cmd.isNotEmpty()) writtenCmds.add(cmd)
            val resp = when {
                cmd.equals("ATZ", true) -> "ELM327 v1.5"
                cmd.equals("ATDPN", true) -> "6"
                cmd.equals("ATRV", true) -> "12.3V"
                cmd.equals("0100", true) -> "7E8 06 41 00 BE 3F B8 11"
                cmd.equals("010C", true) -> "7E8 04 41 0C 1A B8"
                cmd.equals("010D", true) -> "7E8 03 41 0D 64"
                cmd.equals("0105", true) -> "7E8 03 41 05 5A"
                cmd.equals("0110", true) -> "7E8 04 41 10 04 D2"
                cmd.equals("0111", true) -> "7E8 03 41 11 80"
                cmd.equals("010B", true) -> "7E8 03 41 0B 63"
                cmd.equals("010E", true) -> "7E8 03 41 0E 90"
                cmd.equals("010F", true) -> "7E8 03 41 0F 47"
                cmd.equals("0106", true) -> "7E8 03 41 06 80"
                cmd.equals("0107", true) -> "7E8 03 41 07 80"
                cmd.equals("2101", true) -> "61 01 45 5A 32 7D 00 46"
                cmd.equals("03", true) -> "43 01 03 25"
                cmd.equals("1902FF", true) -> "7E8 06 59 02 03 25 29 09"
                cmd.equals("1802FF00", true) -> "58 01 03 25 09"
                else -> "OK"
            }
            schedule((resp + "\r>").toByteArray(Charsets.US_ASCII))
        }

        override fun generateOnIdle(nowMs: Long): ByteArray? = null
    }

    /** Кадр данных Consult I (16 регистров FIXED_REGS). */
    private fun consult1FramePayload(): ByteArray = byteArrayOf(
        0x02, 0x00,         // RPM: 512 * 12.5 = 6400
        0x00, 0xE0.toByte(),// MAF: 224 * 0.005 = 1.12 В
        0x5A,               // Coolant: 90 - 50 = 40 °C
        0x4B,               // O2: 0.75 В
        0x20,               // Speed: 32 * 2 = 64 км/ч
        0x8F.toByte(),      // Battery: 143 * 0.08 = 11.44 В
        0x8A.toByte(),      // TPS: 2.76 В
        0x02,               // dig13: бит idle switch
        0x01, 0x5E.toByte(),// Inj PW: 350 * 0.01 = 3.50 мс
        0x47,               // Timing: 110 - 71 = 39°
        0x32,               // AAC: 50 * 0.5 = 25%
        0x64,               // Alpha trim: 100 -> 0%
        0x01                // Relays: бит A/C
    )

    private companion object {
        /** Кадр данных Consult I (16 регистров FIXED_REGS) — доступен вложенным мокам. */
        fun framePayload(): ByteArray = byteArrayOf(
            0x02, 0x00,         // RPM: 512 * 12.5 = 6400
            0x00, 0xE0.toByte(),// MAF: 224 * 0.005 = 1.12 В
            0x5A,               // Coolant: 90 - 50 = 40 °C
            0x4B,               // O2: 0.75 В
            0x20,               // Speed: 32 * 2 = 64 км/ч
            0x8F.toByte(),      // Battery: 143 * 0.08 = 11.44 В
            0x8A.toByte(),      // TPS: 2.76 В
            0x02,               // dig13: бит idle switch
            0x01, 0x5E.toByte(),// Inj PW: 350 * 0.01 = 3.50 мс
            0x47,               // Timing: 110 - 71 = 39°
            0x32,               // AAC: 50 * 0.5 = 25%
            0x64,               // Alpha trim: 100 -> 0%
            0x01                // Relays: бит A/C
        )
    }

    // ---------------- Reflection-помощники (тестируем реальный код) ----------------

    private fun transportInstance(): Any =
        ConsultTransport::class.java.getDeclaredField("INSTANCE").get(null)

    private fun managerInstance(): Any =
        ConsultManager::class.java.getDeclaredField("INSTANCE").get(null)

    private fun trackerInstance(): Any =
        GpsSatelliteTracker::class.java.getDeclaredField("INSTANCE").get(null)

    private fun fieldOf(obj: Any, name: String): Any? {
        var c: Class<*>? = obj.javaClass
        while (c != null) {
            val f = runCatching { c!!.getDeclaredField(name) }.getOrNull()
            if (f != null) { f.isAccessible = true; return f.get(obj) }
            c = c.superclass
        }
        return null
    }

    private fun callPrivate(obj: Any, name: String, vararg args: Pair<Class<*>, Any?>): Any? {
        val m = obj.javaClass.getDeclaredMethod(name, *args.map { it.first }.toTypedArray())
        m.isAccessible = true
        return m.invoke(obj, *args.map { it.second }.toTypedArray())
    }

    private fun callDetect(link: ByteStreamTransport, mode: ProtocolMode): Any? {
        val m = ConsultTransport::class.java.getDeclaredMethod(
            "detectProtocol",
            ByteStreamTransport::class.java,
            ProtocolMode::class.java,
            Function1::class.java
        )
        m.isAccessible = true
        return m.invoke(transportInstance(), link, mode, null)
    }

    @Before
    fun resetSharedState() {
        ConsultTransport.pauseStreamForService = false
        GpsSatelliteTracker.hasFix = false
    }

    // ---------------- a) Consult I (DDL1) ----------------

    @Test
    fun consult1_init_id_stream_decode_dtc_read_and_clear() {
        val mock = Consult1Mock()
        mock.open()
        val ctx = ConsultTransport.ServiceCtx(mock, "USB • Consult I (MOCK)")

        // 1. Init FF FF EF -> 0x10, затем D0 F0 -> ID (парсинг номера детали)
        val id = ConsultTransport.svcConsult1InitTarget(ctx, 0xEF)
        assertEquals("23710", id)
        assertTrue(mock.writtenInitContains())

        // 2. Поток 16 регистров и чтение кадра (синхронно, без SIOM)
        ConsultTransport.svcConsult1StartStream(ctx, ConsultManager.FIXED_REGS, log = false)
        val frame = ConsultTransport.svcConsult1ReadFrame(ctx, 16, 2000)
        assertTrue("Кадр Consult I не получен", frame != null)
        assertEquals(16, frame!!.size)
        assertEquals(0x0200, ((frame[0].toInt() and 0xFF) shl 8) or (frame[1].toInt() and 0xFF))

        // 3. Расшифровка в RbTelemetry (реальный decodeAndPublishFrame)
        callPrivate(
            managerInstance(), "decodeAndPublishFrame",
            String::class.java to "23710",
            String::class.java to null,
            IntArray::class.java to ConsultManager.FIXED_REGS,
            ByteArray::class.java to frame
        )
        val tel = ConsultManager.telemetry.value
        assertEquals(6400, tel.rpm)
        assertEquals(64, tel.speedKmh)
        assertEquals(40, tel.coolantC)
        assertEquals(0.75f, tel.o2Volts, 0.001f)
        assertEquals(11.44f, tel.batteryV, 0.01f)
        assertEquals(39f, tel.timingDeg, 0.01f)
        assertEquals(3.5f, tel.injPwMs, 0.001f)
        assertEquals(25f, tel.aacPct, 0.01f)
        assertTrue(tel.flagIdleSwitch)
        assertFalse(tel.speedIsGps)

        // 4. Чтение ошибок D1 F0 и сброс C1 F0.
        // Реальный flow (readDtcList): сначала svcConsult1InitTarget, который
        // останавливает поток (0x30) — иначе DTC-ответ смешается с кадрами потока.
        ConsultTransport.svcConsult1Stop(ctx)
        val dtc = ConsultTransport.svcConsult1SendRawAndRead(
            ctx, byteArrayOf(0xD1.toByte(), 0xF0.toByte()), 200
        )
        assertEquals(8, dtc.size)
        assertEquals(0x33, dtc[2].toInt() and 0xFF) // код 33 (O2-датчик)
        assertEquals(0x55, dtc[4].toInt() and 0xFF) // код 55 (нет ошибок)

        val clr = ConsultTransport.svcConsult1SendRawAndRead(
            ctx, byteArrayOf(0xC1.toByte(), 0xF0.toByte()), 200
        )
        assertEquals(3, clr.size)

        // Порт за всю сессию не закрывался
        assertFalse(mock.closeCalled)
        ConsultTransport.svcConsult1Stop(ctx)
    }

    @Test
    fun consult1_frame_parser_tolerates_fragmented_reads() {
        val mock = Consult1Mock()
        mock.open()
        mock.maxChunk = 7 // мост отдаёт кадр «кусочками»
        val ctx = ConsultTransport.ServiceCtx(mock, "USB • Consult I (MOCK)")
        ConsultTransport.svcConsult1StartStream(ctx, ConsultManager.FIXED_REGS)
        val frame = ConsultTransport.svcConsult1ReadFrame(ctx, 16, 2500)
        assertTrue("Фрагментированный кадр не собран", frame != null)
        assertEquals(16, frame!!.size)
        assertEquals(0x0200, ((frame[0].toInt() and 0xFF) shl 8) or (frame[1].toInt() and 0xFF))
    }

    @Test
    fun consult1_init_timeout_keeps_port_open_and_retries() {
        // «Мёртвый» ЭБУ: ни одного ответа — порт должен удерживаться открытым,
        // повторные FF FF EF идут без переоткрытия (без DTR/RTS-ребута моста).
        val mock = Consult1Mock(mute = true)
        mock.open()
        val m = ConsultTransport::class.java.getDeclaredMethod(
            "consult1InitWithRetry",
            ByteStreamTransport::class.java,
            Int::class.javaPrimitiveType,
            Function1::class.java,
            Long::class.javaPrimitiveType
        )
        m.isAccessible = true
        val t0 = System.currentTimeMillis()
        val res = m.invoke(transportInstance(), mock, 0xEF, null, 2300L)
        val elapsed = System.currentTimeMillis() - t0
        assertNull("Init должен вернуть null при отсутствии ответа", res)
        assertTrue("Бюджет повторов должен вырабатываться (было ${elapsed} мс)", elapsed >= 2000)
        assertFalse("Порт НЕ должен закрываться при таймауте init", mock.closeCalled)
        assertTrue("Ожидалось >= 2 попыток FF FF EF (было ${mock.initWrites})", mock.initWrites >= 2)
        assertEquals(0, mock.openCalledRunCount())
    }

    @Test
    fun consult1_detection_auto_chooses_consult_i() {
        val mock = Consult1Mock()
        val proto = callDetect(mock, ProtocolMode.AUTO)
        assertTrue("AUTO должен выбрать Consult I", proto != null)
        val label = fieldOf(proto!!, "label") as String
        assertTrue(label.contains("Consult I"))
        assertEquals("23710", fieldOf(proto, "ecuId"))
        assertFalse(mock.closeCalled)
    }

    // ---------------- b) Consult II (DDL2/KWP через ELM327) ----------------

    @Test
    fun consult2_ddl2_over_elm_init_and_dtc() {
        val mock = ElmMock()
        mock.open()
        val proto = callDetect(mock, ProtocolMode.CONSULT_II_DDL2)
        assertTrue("Consult II не определён", proto != null)
        val label = fieldOf(proto!!, "label") as String
        assertTrue(label.contains("Consult II"))
        // Проверяем реальную последовательность инициализации ATSP5/ATSH/ATIIA
        assertTrue(mock.writtenCmds.contains("ATSP5"))
        assertTrue(mock.writtenCmds.contains("ATSH8110F1"))
        assertTrue(mock.writtenCmds.contains("ATIIA10"))
        // 2101 -> 61 01 (параметры DDL2)
        val resp = ConsultTransport.svcElmCmd(ConsultTransport.ServiceCtx(mock, label), "2101", 1200)
        assertTrue("Ответ 2101 должен содержать 61 01: $resp", resp.contains("61 01"))
        // KWP DTC: запрос 1802FF00 -> 58 01 03 25 09 -> P0325
        val kwpResp = ConsultTransport.svcElmCmd(ConsultTransport.ServiceCtx(mock, label), "1802FF00", 1200)
        val kwpBytes = ConsultTransport.svcElmBytes(kwpResp)
        val dtcs = callPrivate(
            managerInstance(), "parseKwpDtcs",
            java.util.List::class.java to kwpBytes
        ) as List<*>
        assertEquals(1, dtcs.size)
        assertEquals("P0325", (dtcs.first() as ConsultDtc).code)
    }

    // ---------------- c) Consult III (CAN/UDS через ELM327) ----------------

    @Test
    fun consult3_can_over_elm_init_rpm_and_dtc() {
        val mock = ElmMock()
        mock.open()
        val proto = callDetect(mock, ProtocolMode.CONSULT_III_CAN)
        assertTrue("Consult III не определён", proto != null)
        val label = fieldOf(proto!!, "label") as String
        assertTrue(label.contains("Consult III"))
        assertTrue(mock.writtenCmds.contains("ATSP6"))
        assertTrue(mock.writtenCmds.contains("ATSH7E0"))

        // Парсинг PID через приватный readObdSnapshot (реальный код сессии)
        val snap = callPrivate(
            transportInstance(), "readObdSnapshot",
            ByteStreamTransport::class.java to (mock as ByteStreamTransport)
        )
        assertTrue("Снимок OBD пуст", snap != null)
        assertEquals(1710, fieldOf(snap!!, "rpm"))            // (0x1A*256+0xB8)/4
        assertEquals(100, fieldOf(snap, "speedKmh"))          // 0x64
        assertEquals(50, fieldOf(snap, "coolantC"))           // 0x5A-40
        assertEquals(12.34f, fieldOf(snap, "mafGs") as Float, 0.01f)
        assertEquals(8f, fieldOf(snap, "timingDeg") as Float, 0.01f)
        assertEquals(12.3f, fieldOf(snap, "batteryV") as Float, 0.05f)

        // UDS DTC: 59 02 03 25 29 09 -> P0325
        val udsBytes = ConsultTransport.svcElmBytes(
            ConsultTransport.svcElmCmd(ConsultTransport.ServiceCtx(mock, label), "1902FF", 1200)
        )
        val dtcs = callPrivate(managerInstance(), "parseUdsDtcs", java.util.List::class.java to udsBytes) as List<*>
        assertTrue(dtcs.isNotEmpty())
        assertEquals("P0325", (dtcs.first() as ConsultDtc).code)
    }

    // ---------------- d) Стандартный OBD-II (ELM327) ----------------

    @Test
    fun obd2_over_elm_atz_pids_and_dtc() {
        val mock = ElmMock()
        mock.open()
        // ATZ обязателен в детекте
        val proto = callDetect(mock, ProtocolMode.OBD2_ELM327)
        assertTrue("OBD-II не определён", proto != null)
        val label = fieldOf(proto!!, "label") as String
        assertTrue(label.contains("OBD-II"))
        assertTrue(mock.writtenCmds.contains("ATZ"))
        assertTrue(mock.writtenCmds.contains("0100"))

        // 010C -> 1710 rpm, 0105 -> 50 °C (через реальный readObdSnapshot)
        val snap = callPrivate(
            transportInstance(), "readObdSnapshot",
            ByteStreamTransport::class.java to (mock as ByteStreamTransport)
        )
        assertEquals(1710, fieldOf(snap!!, "rpm"))
        assertEquals(50, fieldOf(snap, "coolantC"))

        // Mode 03: 43 01 03 25 -> P0325
        val dtcs = callPrivate(
            managerInstance(), "parseElmDtcs",
            java.util.List::class.java to ConsultTransport.svcElmBytes("43 01 03 25")
        ) as List<*>
        assertEquals(1, dtcs.size)
        assertEquals("P0325", (dtcs.first() as ConsultDtc).code)
    }

    // ---------------- VSS: приоритет GPS над спидометром ----------------

    @Test
    fun vss_gps_priority_and_fallback() {
        val g = trackerInstance()
        // Свежий GPS-фикс: скорость 95 км/ч перекрывает VSS
        GpsSatelliteTracker.hasFix = true
        GpsSatelliteTracker.gpsSpeedKmhValue = 95f
        val f = GpsSatelliteTracker::class.java.getDeclaredField("lastSpeedMs")
        f.isAccessible = true
        f.set(g, System.currentTimeMillis())
        assertEquals(95, GpsSatelliteTracker.gpsSpeedKmh())

        // Устаревшие данные (>5 с) -> null -> откат на VSS автомобиля
        f.set(g, System.currentTimeMillis() - 6000)
        assertNull(GpsSatelliteTracker.gpsSpeedKmh())

        // Нет фикса -> null
        GpsSatelliteTracker.hasFix = false
        f.set(g, System.currentTimeMillis())
        assertNull(GpsSatelliteTracker.gpsSpeedKmh())
    }

    // ---------------- Вспомогательное ----------------

    private fun Consult1Mock.writtenInitContains(): Boolean = initWrites >= 1
    private fun Consult1Mock.openCalledRunCount(): Int = if (openCalled && closeCalled) 1 else 0
}
