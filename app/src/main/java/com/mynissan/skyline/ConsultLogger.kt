package com.mynissan.skyline

import android.content.Context
import android.os.Environment
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.io.FileOutputStream
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ConsultDebugLog {
    val lines = MutableStateFlow(listOf("Система запущена. Ожидание USB-адаптера..."))
    private val buffer = ArrayDeque<String>(400)
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun add(tag: String, msg: String) {
        val entry = fmt.format(Date()) + " [" + tag + "] " + msg
        if (buffer.size >= 350) buffer.removeFirst()
        buffer.addLast(entry)
        lines.value = buffer.toList()
    }

    @Synchronized
    fun clear() {
        buffer.clear()
        lines.value = listOf(fmt.format(Date()) + " [SYS] История подключения очищена")
    }

    @Synchronized
    fun dumpText(): String = buffer.joinToString("\n")

    fun hex(bytes: ByteArray): String =
        if (bytes.isEmpty()) "(пусто)" else bytes.joinToString(" ") { "%02X".format(it) }
}

object TripComputer {
    private var distKm = 0.0
    private var fuelL = 0.0
    private var activeSec = 0.0
    private var lastMs = 0L

    fun reset() {
        distKm = 0.0
        fuelL = 0.0
        activeSec = 0.0
        lastMs = 0L
    }

    fun update(rpm: Int, speedKmh: Int, instLh: Float): List<Float> {
        val now = System.currentTimeMillis()
        if (lastMs == 0L || rpm < 200) {
            lastMs = now
            return stats()
        }
        val dtSec = ((now - lastMs).coerceIn(10, 2000)) / 1000.0
        lastMs = now
        activeSec += dtSec
        distKm += (speedKmh * dtSec) / 3600.0
        fuelL += (instLh * dtSec) / 3600.0
        return stats()
    }

    private fun stats(): List<Float> {
        val avgL100 = if (distKm > 0.05) ((fuelL / distKm) * 100.0).toFloat() else 0f
        val avgSpeed = if (activeSec > 2.0) ((distKm / (activeSec / 3600.0))).toFloat() else 0f
        return listOf(distKm.toFloat(), fuelL.toFloat(), avgL100, avgSpeed, activeSec.toFloat())
    }
}

object OscilloscopeStore {
    val samples = MutableStateFlow<List<ScopeSample>>(emptyList())
    private val buf = ArrayDeque<ScopeSample>(90)

    @Synchronized
    fun push(o2: Float, timing: Float, mafV: Float, rpm: Int) {
        if (buf.size >= 85) buf.removeFirst()
        buf.addLast(ScopeSample(o2, timing, mafV, rpm))
        samples.value = buf.toList()
    }

    @Synchronized
    fun clear() {
        buf.clear()
        samples.value = emptyList()
    }
}

object DynoStore {
    val curve = MutableStateFlow<List<DynoPoint>>(emptyList())
    private val byBand = LinkedHashMap<Int, DynoPoint>()

    @Synchronized
    fun record(rpm: Int, hp: Float, torqueNm: Float) {
        if (rpm < 1500 || hp < 15f) return
        val band = (rpm / 250) * 250
        val prev = byBand[band]
        if (prev == null || hp > prev.hp) {
            byBand[band] = DynoPoint(band, hp, torqueNm)
            curve.value = byBand.values.sortedBy { it.rpm }
        }
    }

    @Synchronized
    fun reset() {
        byBand.clear()
        curve.value = emptyList()
    }
}

object OilTempEstimator {
    private var currentOilC: Float? = null
    private var lastTimeMs: Long = 0L

    fun reset() { currentOilC = null; lastTimeMs = 0L }

    fun update(coolantC: Int, rpm: Int, loadTpMs: Float, speedKmh: Int, hasOilCooler: Boolean): Int {
        val now = System.currentTimeMillis()
        if (currentOilC == null || lastTimeMs == 0L) {
            currentOilC = (coolantC - 4).toFloat()
            lastTimeMs = now
            return currentOilC!!.toInt()
        }
        val dtSec = ((now - lastTimeMs).coerceIn(10, 2000)) / 1000f
        lastTimeMs = now
        val rpmHeat = ((rpm - 1200).coerceAtLeast(0) / 1000f) * 3.8f
        val loadHeat = ((loadTpMs - 2.0f).coerceAtLeast(0f)) * 1.65f
        val speedCooling = if (hasOilCooler && (currentOilC ?: 0f) > 78f) (speedKmh / 100f) * 14.5f else (speedKmh / 100f) * 4.5f
        val warmupOffset = if (coolantC < 75) -8f else 2f
        val targetOil = (coolantC + warmupOffset + rpmHeat + loadHeat - speedCooling).coerceIn(-30f, 150f)
        val tau = if (targetOil > currentOilC!!) 38f else 55f
        val alpha = (dtSec / tau).coerceIn(0.001f, 0.25f)
        currentOilC = currentOilC!! + alpha * (targetOil - currentOilC!!)
        return currentOilC!!.toInt()
    }
}

object EgtEstimator {
    private var currentEgtC: Float? = null
    private var lastTimeMs: Long = 0L

    fun reset() { currentEgtC = null; lastTimeMs = 0L }

    fun update(rpm: Int, loadTpMs: Float, mafGs: Float, timingDeg: Float, coolantC: Int): Int {
        val now = System.currentTimeMillis()
        if (rpm < 200) {
            currentEgtC = maxOf(coolantC.toFloat(), 25f)
            lastTimeMs = now
            return currentEgtC!!.toInt()
        }
        if (currentEgtC == null || lastTimeMs == 0L) {
            currentEgtC = 340f
            lastTimeMs = now
            return 340
        }
        val dtSec = ((now - lastTimeMs).coerceIn(10, 2000)) / 1000f
        lastTimeMs = now
        val baseIdle = 320f
        val loadAdd = (loadTpMs * 34f).coerceIn(0f, 430f)
        val airflowAdd = (mafGs * 0.72f).coerceIn(0f, 220f)
        val retardPenalty = ((22f - timingDeg).coerceAtLeast(0f)) * 3.5f
        val targetEgt = (baseIdle + loadAdd + airflowAdd + retardPenalty).coerceIn(240f, 990f)
        val tau = if (targetEgt > currentEgtC!!) 5.5f else 14.0f
        val alpha = (dtSec / tau).coerceIn(0.01f, 0.45f)
        currentEgtC = currentEgtC!! + alpha * (targetEgt - currentEgtC!!)
        return currentEgtC!!.toInt()
    }
}

object KnockMonitor {
    val events = MutableStateFlow<List<KnockEvent>>(emptyList())
    private var lastEventMs: Long = 0L
    private var maxRetard: Int = 0
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun reset() {
        events.value = emptyList()
        lastEventMs = 0L
        maxRetard = 0
    }

    fun evaluate(rpm: Int, loadTpMs: Float, mafGs: Float, mafVolts: Float, timingDeg: Float, timingTrimDeg: Int, isTurbo: Boolean): Triple<Boolean, Int, Int> {
        if (rpm < 1800 || loadTpMs < 3.2f || timingDeg <= 0f) return Triple(false, 0, maxRetard)
        val rpmAdvance = ((rpm - 1800) / 450f).coerceIn(0f, 12f)
        val loadRetard = ((loadTpMs - 3.2f) * (if (isTurbo) 1.65f else 1.15f)).coerceIn(0f, 16f)
        val expectedBase = (23f + rpmAdvance - loadRetard + timingTrimDeg).coerceIn(10f, 36f)
        val dropDeg = (expectedBase - timingDeg).toInt()
        if (dropDeg >= 3) {
            if (dropDeg > maxRetard) maxRetard = dropDeg
            val now = System.currentTimeMillis()
            if (now - lastEventMs >= 900L) {
                lastEventMs = now
                val ev = KnockEvent(now, fmt.format(Date(now)), rpm, mafGs, mafVolts, loadTpMs, dropDeg)
                events.value = (events.value + ev).takeLast(120)
            }
            return Triple(true, dropDeg, maxRetard)
        }
        return Triple(false, 0, maxRetard)
    }
}

object O2HealthMonitor {
    private var lastSwitchMs: Long = 0L
    private var lastWasHigh: Boolean? = null
    private var warmRunStartMs: Long = 0L
    @Volatile var hasDtcO2Fault: Boolean = false

    fun reset() { lastSwitchMs = 0L; lastWasHigh = null; warmRunStartMs = 0L }

    fun evaluate(rpm: Int, coolantC: Int, o2Volts: Float, idleSw: Boolean): Pair<Boolean, String> {
        if (hasDtcO2Fault) return true to "В памяти ЭБУ зафиксирована ошибка кислородного датчика (код 33 / 53)"
        val now = System.currentTimeMillis()
        if (rpm < 550 || coolantC < 70) { warmRunStartMs = 0L; return false to "" }
        if (warmRunStartMs == 0L) { warmRunStartMs = now; lastSwitchMs = now; lastWasHigh = o2Volts >= 0.45f; return false to "" }
        if ((now - warmRunStartMs) > 5000L && (o2Volts < 0.03f || o2Volts > 1.15f)) {
            return true to "Некорректный сигнал лямбды (%.2f В) на прогретом моторе — обрыв цепи или нет подогрева".format(o2Volts)
        }
        val isHigh = o2Volts >= 0.45f
        if (lastWasHigh != null && isHigh != lastWasHigh) { lastSwitchMs = now; lastWasHigh = isHigh }
        val stuckSec = (now - lastSwitchMs) / 1000L
        if (rpm < 1500 && (now - warmRunStartMs) > 8000L && stuckSec >= 8L) {
            return true to "Лямбда-зонд завис на %.2f В (нет переключений %d сек на прогретом ХХ)".format(o2Volts, stuckSec)
        }
        return false to ""
    }
}
object ConsultCsvLogger {
    val isLogging = MutableStateFlow(false)
    val currentLogName = MutableStateFlow(null as String?)
    private var logWriter: FileWriter? = null
    private var logLineCount = 0

    fun getLogsDir(ctx: Context): File {
        val publicDocs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        val dir = File(publicDocs, "MyNissan_Logs")
        if (!dir.exists() && !dir.mkdirs()) {
            return File(ctx.getExternalFilesDir(null), "logs").apply { mkdirs() }
        }
        return dir
    }

    fun listLogs(ctx: Context): List<File> = getLogsDir(ctx)
        .listFiles()
        ?.filter { it.extension == "csv" || it.extension == "txt" || it.extension == "bin" }
        ?.sortedByDescending { it.name }
        ?: emptyList()

    fun saveRomDumpToFile(ctx: Context, ecuPart: String, data: ByteArray): File? {
        return runCatching {
            val dir = getLogsDir(ctx)
            val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
            val safeId = ecuPart.filter { it.isLetterOrDigit() }.ifEmpty { "RB" }
            val file = File(dir, "ECU_ROM_" + safeId + "_" + stamp + ".bin")
            FileOutputStream(file).use { it.write(data) }
            file
        }.getOrNull()
    }

    fun saveDebugLogToFile(ctx: Context, statusText: String): File? {
        return runCatching {
            val dir = getLogsDir(ctx)
            val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
            val file = File(dir, "Consult_SystemLog_" + stamp + ".txt")
            FileWriter(file, false).use { w ->
                w.write("=== Nissan CarPulse System & USB Log ===\n")
                w.write("Profile: " + CarProfileStore.profile.value.shortTitle + "\n")
                w.write("Status: " + statusText + "\n\n")
                w.write(ConsultDebugLog.dumpText())
                w.write("\n")
            }
            file
        }.getOrNull()
    }

    fun start(ctx: Context) {
        if (isLogging.value) return
        val dir = getLogsDir(ctx)
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val prof = CarProfileStore.profile.value
        val file = File(dir, "Nissan_" + prof.chassis + "_" + prof.engine + "_" + stamp + ".csv")
        runCatching {
            logWriter = FileWriter(file, true).apply {
                write("Time,RPM,Speed_kmh,Coolant_C,OilTemp_est_C,EGT_est_C,Battery_V,MAF1_V,Airflow_gs,TPS_V,TPS_pct,InjPW_ms,InjDuty_pct,Load_TP_ms,Timing_deg,Knock_Retard_deg,Knock_Active,Est_HP,Est_Torque_Nm,AAC_pct,O2_V,Boost_bar,Fuel_Lh,IdleSw,PS_Sw,VCT_Sol,ClosedLoop,Gear,Range,ATF_C,Turbine_RPM,LockUp_pct,LinePressure_pct,TCU_TPS_V,TCU_Batt_V\n")
                flush()
            }
            logLineCount = 0
            currentLogName.value = file.name
            isLogging.value = true
        }
    }

    fun stop() {
        isLogging.value = false
        currentLogName.value = null
        runCatching {
            logWriter?.flush()
            logWriter?.close()
        }
        logWriter = null
    }

    fun recordRow(d: RbTelemetry) {
        val w = logWriter ?: return
        val timeStr = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        val row = listOf(
            timeStr, d.rpm.toString(), d.speedKmh.toString(), d.coolantC.toString(),
            d.oilTempEstC.toString(), d.egtEstC.toString(),
            "%.2f".format(Locale.US, d.batteryV), "%.3f".format(Locale.US, d.maf1Volts),
            "%.1f".format(Locale.US, d.mafGs), "%.2f".format(Locale.US, d.tpsVolts),
            "%.1f".format(Locale.US, d.tpsPct), "%.2f".format(Locale.US, d.injPwMs),
            "%.1f".format(Locale.US, d.injDutyPct), "%.2f".format(Locale.US, d.loadTpMs),
            "%.1f".format(Locale.US, d.timingDeg), d.knockRetardDeg.toString(),
            if (d.knockActive) "1" else "0",
            d.estHp.toString(), d.estTorqueNm.toString(),
            "%.1f".format(Locale.US, d.aacPct),
            "%.2f".format(Locale.US, d.o2Volts),
            d.boostBar?.let { "%.2f".format(Locale.US, it) } ?: "",
            "%.2f".format(Locale.US, d.instLh),
            if (d.flagIdleSwitch) "1" else "0",
            if (d.flagPowerSteering) "1" else "0",
            if (d.flagVctSolenoid) "1" else "0",
            if (d.flagClosedLoop) "1" else "0",
            d.gear?.toString() ?: "",
            d.range,
            d.atfC?.toString() ?: "",
            d.turbineRpm?.toString() ?: "",
            "%.1f".format(Locale.US, d.lockUpPct),
            "%.1f".format(Locale.US, d.linePressurePct),
            "%.2f".format(Locale.US, d.tcuTpsVolts),
            "%.2f".format(Locale.US, d.tcuBatteryV)
        ).joinToString(",") + "\n"

        runCatching {
            w.write(row)
            if (++logLineCount % 15 == 0) w.flush()
        }
    }
}

object ConsultCodeTables {
    val nissanEcuCodes = mapOf(
        0x11 to ("Crank Angle Sensor (CAS)" to "Датчик положения распредвала / коленвала (CAS)"),
        0x12 to ("Air Flow Meter (MAF 1)" to "Расходомер воздуха (MAF 1)"),
        0x13 to ("Coolant Temp Sensor" to "Датчик температуры ОЖ (ДТОЖ)"),
        0x14 to ("Vehicle Speed Sensor" to "Датчик скорости"),
        0x15 to ("Air Flow Meter 2 (RB26)" to "Второй расходомер воздуха (MAF 2)"),
        0x21 to ("Ignition Signal" to "Цепь зажигания (катушки / коммутатор)"),
        0x23 to ("Idle Switch (TPS)" to "Концевик холостого хода"),
        0x25 to ("IACV / AAC Valve" to "Клапан холостого хода (AAC)"),
        0x33 to ("Heated O2 Sensor 1" to "Кислородный датчик 1 (лямбда)"),
        0x34 to ("Knock Sensor" to "Датчик детонации"),
        0x41 to ("Intake Air Temp" to "Датчик температуры впуска"),
        0x43 to ("Throttle Position Sensor" to "Датчик положения дросселя (TPS)"),
        0x51 to ("Injector Circuit" to "Цепь топливных форсунок"),
        0x53 to ("Heated O2 Sensor 2" to "Второй кислородный датчик (RB26)"),
        0x54 to ("A/T Control Signal" to "Нет сигнала от блока АКПП"),
        0x55 to ("No Malfunction" to "Ошибок двигателя нет (Код 55)"),
    )

    val nissanTcuCodes = mapOf(
        0x01 to ("Revolution Sensor Circuit" to "Датчик оборотов выходного вала АКПП"),
        0x02 to ("Vehicle Speed Sensor (A/T)" to "Датчик скорости приборной панели / АКПП"),
        0x03 to ("Throttle Position Sensor Signal" to "Сигнал датчика дросселя (TPS) на АКПП"),
        0x04 to ("Shift Solenoid Valve A" to "Соленоид переключения передач A"),
        0x05 to ("Shift Solenoid Valve B" to "Соленоид переключения передач B"),
        0x06 to ("Overrun Clutch Solenoid" to "Соленоид обгонной муфты (Overrun Clutch)"),
        0x07 to ("TCC Lock-Up Solenoid" to "Соленоид блокировки гидротрансформатора"),
        0x08 to ("ATF Temp Sensor / Voltage" to "Датчик температуры ATF или питание блока АКПП"),
        0x09 to ("Engine Speed (RPM) Signal" to "Нет сигнала оборотов двигателя от ЭБУ"),
        0x0A to ("Line Pressure Solenoid" to "Соленоид регулировки давления в магистрали"),
        0x0B to ("Inhibitor Switch (Selector)" to "Датчик положения селектора АКПП"),
        0x0C to ("Kickdown Switch Circuit" to "Цепь кнопки кикдауна (Kickdown Switch)"),
    )

    val nissanAbsCodes = mapOf(
        0x11 to ("Front Right Wheel Sensor (Open)" to "Передний правый датчик АБС (обрыв цепи)"),
        0x12 to ("Front Right Wheel Sensor (Short)" to "Передний правый датчик АБС (замыкание / зазор)"),
        0x15 to ("Front Left Wheel Sensor (Open)" to "Передний левый датчик АБС (обрыв цепи)"),
        0x16 to ("Front Left Wheel Sensor (Short)" to "Передний левый датчик АБС (замыкание / зазор)"),
        0x21 to ("Rear Right Wheel Sensor (Open)" to "Задний правый датчик АБС (обрыв цепи)"),
        0x22 to ("Rear Right Wheel Sensor (Short)" to "Задний правый датчик АБС (замыкание / зазор)"),
        0x25 to ("Rear Left Wheel Sensor (Open)" to "Задний левый датчик АБС (обрыв цепи)"),
        0x26 to ("Rear Left Wheel Sensor (Short)" to "Задний левый датчик АБС (замыкание / зазор)"),
        0x41 to ("Front Right Actuator Solenoid" to "Клапан модулятора АБС (передний правый)"),
        0x45 to ("Front Left Actuator Solenoid" to "Клапан модулятора АБС (передний левый)"),
        0x51 to ("Rear Actuator Solenoid" to "Клапан модулятора АБС (задний контур)"),
        0x55 to ("No Malfunction (ABS OK)" to "Ошибок системы ABS нет"),
        0x61 to ("ABS Actuator Motor / Relay" to "Насос-мотор или реле модулятора АБС"),
        0x71 to ("ABS Control Unit / Battery V" to "Питание или блок управления АБС"),
    )

    val nissanAttesaCodes = mapOf(
        0x01 to ("Front Right Wheel Speed (4WD)" to "Датчик скорости переднего правого колеса (ATTESA)"),
        0x02 to ("Front Left Wheel Speed (4WD)" to "Датчик скорости переднего левого колеса (ATTESA)"),
        0x03 to ("Rear Right Wheel Speed (4WD)" to "Датчик скорости заднего правого колеса (ATTESA)"),
        0x04 to ("Rear Left Wheel Speed (4WD)" to "Датчик скорости заднего левого колеса (ATTESA)"),
        0x07 to ("G-Sensor (Longitudinal / Lateral)" to "Датчик ускорений G-Sensor (под подлокотником)"),
        0x09 to ("ETS Oil Pressure Sensor" to "Датчик давления масла в гидросистеме ATTESA"),
        0x0B to ("ETS Hydraulic Pump Motor" to "Насос гидроаккумулятора полного привода (в багажнике)"),
        0x0C to ("ETS Solenoid Valve" to "Пропорциональный соленоид давления ATTESA"),
        0x0E to ("TPS Signal to ATTESA ECU" to "Нет сигнала дросселя (TPS) на блок 4WD"),
        0x55 to ("No Malfunction (ATTESA OK)" to "Ошибок полного привода ATTESA E-TS нет"),
    )

    val nissanHicasCodes = mapOf(
        0x01 to ("HICAS Motor Circuit" to "Электромотор задней рулевой рейки HICAS"),
        0x02 to ("Vehicle Speed Sensor (HICAS)" to "Нет сигнала скорости от приборной панели"),
        0x03 to ("Steering Angle Sensor" to "Датчик угла поворота переднего руля"),
        0x04 to ("Rear Steering Sensor" to "Датчик положения задней рейки (Main / Sub)"),
        0x05 to ("Engine Speed Signal (HICAS)" to "Нет сигнала оборотов двигателя на блок HICAS"),
        0x06 to ("Clutch / Neutral Switch" to "Датчик педали сцепления / нейтрали"),
        0x55 to ("No Malfunction (HICAS OK)" to "Ошибок системы Super HICAS нет"),
    )

    val nissanClimateCodes = mapOf(
        0x21 to "Датчик температуры воздуха в салоне (In-vehicle Sensor)",
        0x22 to "Датчик температуры наружного воздуха (Ambient Sensor)",
        0x24 to "Датчик температуры испарителя (Intake / Evap Sensor)",
        0x25 to "Датчик солнечной радиации (Sunload Sensor)",
        0x26 to "Потенциометр заслонки смешивания воздуха (Air Mix Door PBR)",
    )
    fun getDtcGuide(hexCode: String, targetDest: Int = 0xEF): DtcGuide {
        val code = hexCode.uppercase()
        if (code == "00" || code == "55") {
            return DtcGuide(
                summary = "Память самодиагностики выбранного блока чиста — активных и сохранённых неисправностей не зафиксировано.",
                suspectParts = listOf("Все контролируемые датчики и исполнительные механизмы в норме"),
                repairSteps = listOf("Ремонт не требуется. Можно продолжать штатную эксплуатацию.")
            )
        }
        return when (targetDest) {
            0xEA -> when (code) {
                "01" -> DtcGuide("Обрыв или замыкание датчика оборотов выходного вала АКПП.", listOf("Датчик оборотов на корпусе АКПП", "Разъём жгута АКПП", "Стружка на сердечнике"), listOf("1. Проверьте разъём датчика на корпусе АКПП.", "2. Сопротивление обмотки должно быть ~500–650 Ом."))
                "04", "05" -> DtcGuide("Обрыв или замыкание в цепи соленоида переключения передач A/B.", listOf("Соленоиды в гидроблоке АКПП", "Внутренняя проводка поддона АКПП"), listOf("1. Измерьте сопротивление пина соленоида на массу (~20–30 Ом).", "2. При обрыве замените сборку соленоидов в поддоне."))
                "0A" -> DtcGuide("Неисправность в цепи соленоида линейного давления — АКПП переключается с жёсткими пинками.", listOf("Балластный резистор АКПП под капотом (на брызговике)", "Соленоид давления в гидроблоке"), listOf("1. Проверьте керамический балластный резистор под капотом (~11–15 Ом).", "2. Измерьте сопротивление соленоида давления (~2.5–5 Ом)."))
                else -> DtcGuide("Электрическая неисправность в системе управления АКПП (код $code).", listOf("Жгут и разъёмы АКПП", "Соленоиды гидроблока RE4R01A/03A"), listOf("1. Проверьте разъёмы жгута АКПП на влагу/масло ATF.", "2. Сбросьте ошибки и проверьте повторно."))
            }
            0xE1 -> DtcGuide(
                summary = "Неисправность в системе антиблокировки тормозов ABS (код $code).",
                suspectParts = listOf("Колёсный датчик вращения ABS и его проводка в арке", "Загрязнение зубчатого венца ступицы", "Реле или мотор модулятора ABS под капотом"),
                repairSteps = listOf("1. Проверьте сопротивление указанного колёсного датчика (норма ~0.9–1.3 кОм) и целостность провода при повороте руля.", "2. Очистите зубчатое кольцо на ступице от грязи и металлической пыли.", "3. Проверьте предохранители ABS и разъём гидроблока.")
            )
            0xE3 -> DtcGuide(
                summary = "Неисправность в системе полного привода ATTESA E-TS (код $code) — автомобиль переведён в заднеприводный режим.",
                suspectParts = listOf("Датчик ускорений G-Sensor (в центральном тоннеле)", "Насос и датчик давления ATTESA в багажнике", "Датчики скорости колёс", "Уровень жидкости Nissan Matic D в бачке ATTESA"),
                repairSteps = listOf("1. Проверьте уровень жидкости в бачке ATTESA в багажнике.", "2. При ошибке 07 проверьте разъём G-Sensor под подлокотником.", "3. Проверьте предохранитель насоса 4WD и сбросьте коды.")
            )
            0xE4 -> DtcGuide(
                summary = "Неисправность в системе подруливания задних колёс Super HICAS (код $code).",
                suspectParts = listOf("Электромотор задней рулевой рейки", "Датчик угла поворота руля в рулевой колонке", "Датчик положения задней рейки", "Сигнал скорости от приборки"),
                repairSteps = listOf("1. Проверьте разъёмы на задней рулевой рейке и силовое питание HICAS.", "2. Во вкладке «Тесты» запустите принудительный поворот рейки влево/вправо для проверки мотора.")
            )
            else -> when (code) {
                "11" -> DtcGuide("Нет опорного сигнала от датчика распредвала/коленвала (CAS).", listOf("Датчик CAS на торце ГБЦ", "Разъём и жгут CAS"), listOf("1. Проверьте разъём CAS и наличие +12В/массы.", "2. Проверьте приводной шлиц датчика."))
                "12", "15" -> DtcGuide("Выход сигнала расходомера воздуха (MAF) за пределы нормы.", listOf("Датчик MAF", "Отпайка контактов разъёма внутри платы MAF", "Подсос воздуха после MAF"), listOf("1. На ХХ вольтаж MAF должен быть ~1.0–1.2 В.", "2. Пропаяйте ножки разъёма внутри датчика MAF."))
                "13" -> DtcGuide("Обрыв или замыкание в цепи двухконтактного датчика температуры ОЖ (ДТОЖ).", listOf("Двухпиновый датчик ОЖ на верхнем патрубке ГБЦ", "Окисленный разъём"), listOf("1. Посмотрите ОЖ в приложении (-50 °C = обрыв).", "2. Очистите контакты двухпиновой фишки."))
                "21" -> DtcGuide("Нет сигнала подтверждения зажигания в цепи катушек или коммутатора.", listOf("Коммутатор зажигания (Igniter)", "Катушки 1–6", "Моторная коса катушек"), listOf("1. Осмотрите проводку катушек под крышкой ГБЦ.", "2. Используйте тест Power Balance во вкладке «Тесты» для поиска неработающего цилиндра."))
                "23" -> DtcGuide("Некорректный сигнал концевика холостого хода в датчике дросселя (TPS).", listOf("Датчик TPS", "Сбитая регулировка TPS"), listOf("1. На заглушенном моторе с зажиганием отрегулируйте TPS на 0.44–0.48 В, чтобы загорелась зелёная плашка «КОНЦ. ХХ»."))
                "33", "53" -> DtcGuide("Кислородный датчик (лямбда) не переключает смесь или неисправен подогрев.", listOf("Кислородный датчик в даунпайпе", "Предохранитель подогрева O2"), listOf("1. На прогретом ХХ вольтаж лямбды должен меняться 0.1–0.85 В.", "2. Если замер на 0.00 В или 1.27 В — проверьте питание подогрева и замените датчик."))
                "34" -> DtcGuide("Обрыв цепи датчика детонации (Knock Sensor) — ЭБУ ушёл в аварийный поздний УОЗ.", listOf("Датчик детонации на блоке цилиндров", "Экранированный кабель датчика"), listOf("1. Проверьте фишку датчика детонации под впускным коллектором.", "2. Сопротивление датчика на массу должно быть ~500–620 кОм."))
                else -> DtcGuide("Отклонение сигнала по цепи управления двигателя (код $code).", listOf("Соответствующий датчик или клапан", "Разъём и проводка"), listOf("1. Проверьте контакты разъёма и питание цепи.", "2. Сбросьте ошибки и проверьте повторное появление."))
            }
        }
    }
}