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
                val prof = CarProfileStore.profile.value
                val tel = ConsultManager.telemetry.value
                w.write("=== SkyDash System & USB Log ===\n")
                w.write("Дата: " + stamp + "\n")
                w.write("Авто: " + prof.displayTitle + " (" + prof.shortTitle + ")\n")
                w.write("Двигатель/КПП: " + prof.engine + " / " + prof.gearbox + "\n")
                w.write("ECU: " + (tel.ecuId.ifBlank { "не определён" }) + "\n")
                w.write("Протокол: " + (tel.protocolLabel.ifBlank { "не определён" }) + "\n")
                w.write("Статус: " + statusText + "\n\n")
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
            val tel = ConsultManager.telemetry.value
            logWriter = FileWriter(file, true).apply {
                write("# Авто: " + prof.displayTitle + " | ECU: " + (tel.ecuId.ifBlank { "не определён" }) + " | Протокол: " + (tel.protocolLabel.ifBlank { "не определён" }) + "\n")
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
        0x11 to ("Crank Angle Sensor (CAS)" to "Датчик положения коленвала / распредвала (CAS)"),
        0x12 to ("Air Flow Meter (MAF 1)" to "Расходомер воздуха (MAF 1)"),
        0x13 to ("Coolant Temp Sensor" to "Датчик температуры ОЖ (ECT)"),
        0x14 to ("Vehicle Speed Sensor" to "Датчик скорости"),
        0x15 to ("Air Flow Meter 2 (RB26)" to "Второй расходомер воздуха (MAF 2)"),
        0x21 to ("Ignition Signal" to "Сигнал зажигания (катушки / коммутатор)"),
        0x23 to ("Idle Switch (TPS)" to "Концевик холостого хода"),
        0x25 to ("IACV / AAC Valve" to "Клапан холостого хода (AAC)"),
        0x33 to ("Heated O2 Sensor 1" to "Лямбда-зонд 1 (левая/правая банка)"),
        0x34 to ("Knock Sensor" to "Датчик детонации"),
        0x41 to ("Intake Air Temp" to "Датчик температуры воздуха на впуске"),
        0x43 to ("Throttle Position Sensor" to "Датчик положения дросселя (TPS)"),
        0x51 to ("Injector Circuit" to "Цепь управления форсунками"),
        0x53 to ("Heated O2 Sensor 2" to "Второй лямбда-зонд (RB26)"),
        0x54 to ("A/T Control Signal" to "Нет сигнала от блока АКПП"),
        0x55 to ("No Malfunction" to "Ошибок не обнаружено (код 55)")
    )

    val nissanTcuCodes = mapOf(
        0x01 to ("Revolution Sensor Circuit" to "Датчик оборотов выходного вала АКПП"),
        0x02 to ("Vehicle Speed Sensor (A/T)" to "Датчик скорости привода спидометра / АКПП"),
        0x03 to ("Throttle Position Sensor (A/T)" to "Датчик TPS (сигнал для АКПП)"),
        0x04 to ("Shift Solenoid Valve A" to "Соленоид переключения A (Shift A)"),
        0x05 to ("Shift Solenoid Valve B" to "Соленоид переключения B (Shift B)"),
        0x07 to ("Overrun Clutch Solenoid" to "Соленоид Overrun Clutch"),
        0x08 to ("Fluid Temp Sensor" to "Датчик температуры жидкости АКПП (ATF)"),
        0x11 to ("Line Pressure Solenoid" to "Соленоид линейного давления (Line Pressure)"),
        0x12 to ("TCC Solenoid" to "Соленоид блокировки гидротрансформатора (Lock-up)"),
        0x13 to ("TCC On/Off Solenoid" to "Соленоид Lock-up On/Off"),
        0x15 to ("Turbine Revolution Sensor" to "Датчик оборотов турбины (входной вал)")
    )

    val nissanAttesaCodes = mapOf(
        0x11 to ("4WD Warning Light" to "Сигнализатор неисправности системы 4WD"),
        0x21 to ("G-Sensor Circuit" to "Цепь G-сенсора (датчик продольного ускорения)"),
        0x31 to ("G-Sensor Circuit (Lateral)" to "Цепь бокового G-сенсора"),
        0x52 to ("Pump Motor Relay Circuit" to "Цепь реле мотора насоса ATTESA"),
        0x53 to ("Pump Motor Relay (ON fail)" to "Реле мотора насоса — не отключается"),
        0x61 to ("Pump Motor Circuit" to "Цепь мотора насоса ATTESA E-TS"),
        0x71 to ("Torque Split Sender (Front)" to "Цепь датчика момента передней муфты")
    )

    val nissanAbsCodes = mapOf(
        0x12 to ("FR Wheel Sensor" to "Датчик ABS передний правый (FR)"),
        0x13 to ("FL Wheel Sensor" to "Датчик ABS передний левый (FL)"),
        0x14 to ("RR Wheel Sensor" to "Датчик ABS задний правый (RR)"),
        0x15 to ("RL Wheel Sensor" to "Датчик ABS задний левый (RL)"),
        0x16 to ("Stop Lamp Switch" to "Датчик стоп-сигнала"),
        0x18 to ("G-Sensor Circuit" to "Датчик продольного ускорения (G-sensor)"),
        0x21 to ("FR Inlet Solenoid" to "Впускной клапан ABS передний правый"),
        0x22 to ("FR Outlet Solenoid" to "Выпускной клапан ABS передний правый"),
        0x25 to ("Actuator Solenoid" to "Соленоид модулятора ABS / ошибка клапана"),
        0x41 to ("Actuator Motor" to "Мотор насоса ABS"),
        0x51 to ("Actuator Motor Relay" to "Реле мотора ABS / залипание мотора"),
        0x55 to ("No Malfunction" to "Ошибок ABS не обнаружено"),
        0x63 to ("Solenoid Valve" to "Клапан соленоида ABS"),
        0x71 to ("Control Unit (ECU)" to "Блок управления ABS (внутренняя ошибка)")
    )

    val nissanHicasCodes = mapOf(
        0x01 to ("Power Supply" to "Питание блока HICAS"),
        0x11 to ("HICAS Motor Output" to "Выход на мотор HICAS"),
        0x21 to ("Main Sensor (Steering Angle)" to "Главный датчик угла поворота руля"),
        0x22 to ("Sub Sensor (Steering Angle)" to "Доп. датчик угла поворота руля"),
        0x31 to ("Vehicle Speed Sensor" to "Датчик скорости автомобиля"),
        0x41 to ("Rear Main Sensor" to "Главный датчик задней рейки"),
        0x42 to ("Rear Sub Sensor" to "Доп. датчик задней рейки"),
        0x51 to ("HICAS Control Unit" to "Блок управления HICAS (внутренняя ошибка)")
    )

    val standardObdCodes = mapOf(
        "P0100" to ("MAF Circuit Malfunction" to "Неисправность цепи расходомера воздуха (MAF)"),
        "P0105" to ("MAP Circuit Malfunction" to "Неисправность датчика абсолютного давления (MAP)"),
        "P0110" to ("IAT Circuit Malfunction" to "Неисправность датчика температуры впускного воздуха (IAT)"),
        "P0115" to ("ECT Circuit Malfunction" to "Неисправность датчика температуры охлаждающей жидкости (ECT)"),
        "P0120" to ("TPS Circuit Malfunction" to "Неисправность датчика положения дросселя (TPS)"),
        "P0130" to ("O2 Sensor Circuit Bank 1" to "Неисправность цепи лямбда-зонда (банк 1)"),
        "P0171" to ("System Too Lean Bank 1" to "Слишком бедная смесь (банк 1)"),
        "P0172" to ("System Too Rich Bank 1" to "Слишком богатая смесь (банк 1)"),
        "P0300" to ("Random/Multiple Misfire" to "Обнаружены случайные пропуски зажигания"),
        "P0301" to ("Cylinder 1 Misfire" to "Пропуск зажигания в цилиндре 1"),
        "P0302" to ("Cylinder 2 Misfire" to "Пропуск зажигания в цилиндре 2"),
        "P0303" to ("Cylinder 3 Misfire" to "Пропуск зажигания в цилиндре 3"),
        "P0304" to ("Cylinder 4 Misfire" to "Пропуск зажигания в цилиндре 4"),
        "P0305" to ("Cylinder 5 Misfire" to "Пропуск зажигания в цилиндре 5"),
        "P0306" to ("Cylinder 6 Misfire" to "Пропуск зажигания в цилиндре 6"),
        "P0325" to ("Knock Sensor Malfunction" to "Неисправность датчика детонации"),
        "P0335" to ("CKP Sensor Malfunction" to "Неисправность датчика положения коленвала (CKP)"),
        "P0340" to ("CMP Sensor Malfunction" to "Неисправность датчика положения распредвала (CMP)"),
        "P0400" to ("EGR Flow Malfunction" to "Неисправность системы EGR"),
        "P0420" to ("Catalyst Efficiency Low" to "Низкая эффективность катализатора (банк 1)"),
        "P0440" to ("EVAP System Malfunction" to "Неисправность системы улавливания паров топлива (EVAP)"),
        "P0500" to ("Vehicle Speed Sensor" to "Неисправность датчика скорости автомобиля"),
        "P0505" to ("IAC System Malfunction" to "Неисправность системы холостого хода (IAC)"),
        "P0600" to ("Serial Communication Link" to "Ошибка связи между блоками управления")
    )

    fun getSmartFix(code: Int, isEcu: Boolean, isTcu: Boolean, isAbs: Boolean = false, isHicas: Boolean = false): String {
        if (code == 0x55) return "Ошибок нет. Система в норме."
        val info = when {
            isEcu -> nissanEcuCodes[code]
            isTcu -> nissanTcuCodes[code]
            isAbs -> nissanAbsCodes[code]
            isHicas -> nissanHicasCodes[code]
            else -> null
        }
        if (info == null) return "Неизвестная ошибка. Сохраните отчёт и проверьте распиновку/источник кода."

        val (name, desc) = info
        val base = "$name: $desc."

        val action = when {
            isEcu && code == 0x11 -> "Проверьте датчик положения коленвала (CAS), его разъём и проводку. Частая причина: плохой контакт или износ."
            isEcu && (code == 0x12 || code == 0x15) -> "Проверьте разъём MAF и утечки воздуха после фильтра. Очистите MAF спецсредством."
            isEcu && code == 0x13 -> "Проверьте датчик температуры ОЖ и контакты. Если температура на приборке странная — начните с него."
            isEcu && code == 0x34 -> "Проверьте разъём датчика детонации, момент затяжки и проводку. Убедитесь, что нет реальной детонации."
            isEcu && code == 0x43 -> "Проверьте TPS: напряжение на холостом ходу, плавность хода и разъём."
            isEcu && code == 0x51 -> "Проверьте цепь форсунок, разъёмы и проводку. Измерьте сопротивление форсунок."
            isEcu && (code == 0x33 || code == 0x53) -> "Проверьте лямбда-зонд, подогрев и подсос воздуха во впуске/выхлопе."

            isTcu && code == 0x08 -> "Проверьте датчик температуры ATF и проводку. Если температура АКПП неадекватная — начните с него."
            isTcu && code == 0x03 -> "Проверьте сигнал TPS, идущий в АКПП. Некорректный TPS вызывает жёсткие переключения."
            isTcu && code == 0x15 -> "Проверьте датчик оборотов турбины (входной вал) и разъём."

            isAbs && (code == 0x12 || code == 0x13 || code == 0x14 || code == 0x15) -> "Проверьте датчик ABS на колесе, зазор, зубчатое кольцо и проводку в арке."
            isAbs && code == 0x16 -> "Проверьте концевик стоп-сигнала и питание на нём."
            isAbs && (code == 0x41 || code == 0x51) -> "Проверьте мотор/реле насоса ABS, питание и массу блока."
            isHicas -> "Проверьте датчики угла/рейки HICAS, питание блока и разъёмы. После ремонта может потребоваться калибровка."

            else -> "Проверьте разъём датчика, проводку на обрыв/КЗ и питание/массу."
        }

        return "$base $action"
    }
}
