package com.mynissan.skyline

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import kotlin.math.sin

object VoiceAlertManager {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val lastSpokenMap = HashMap<String, Long>()

    fun init(ctx: Context) {
        if (tts != null) return
        tts = TextToSpeech(ctx.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = tts?.setLanguage(Locale("ru", "RU"))
                ready = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
            }
        }
    }

    fun checkAndSpeak(d: RbTelemetry) {
        if (!ready || !d.connected || !CarProfileStore.profile.value.voiceAlertsEnabled) return
        val now = System.currentTimeMillis()
        when {
            d.knockActive && d.knockRetardDeg >= 4 -> speakOnce("knock", "Внимание, детонация! Откат угла зажигания.", now, 12000L)
            d.coolantC > 102 -> speakOnce("coolant", "Внимание! Высокая температура антифриза, ${d.coolantC} градусов.", now, 25000L)
            d.oilTempEstC > 118 -> speakOnce("oil", "Внимание! Перегрев масла, ${d.oilTempEstC} градусов.", now, 25000L)
            d.egtEstC > 930 -> speakOnce("egt", "Высокая температура выхлопа, ${d.egtEstC} градусов.", now, 20000L)
            d.batteryV in 0.5f..11.9f -> speakOnce("batt", "Низкое напряжение бортовой сети.", now, 30000L)
        }
    }

    private fun speakOnce(key: String, phrase: String, nowMs: Long, cooldownMs: Long) {
        val prev = lastSpokenMap[key] ?: 0L
        if (nowMs - prev < cooldownMs) return
        lastSpokenMap[key] = nowMs
        tts?.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, key)
    }
}

object GpsSatelliteTracker {
    @Volatile var usedSatellites: Int = 0
    @Volatile var hasFix: Boolean = false
    private var started = false

    @SuppressLint("MissingPermission")
    fun start(ctx: Context) {
        if (started) return
        val hasFine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine) return

        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        started = true
        val mainHandler = Handler(Looper.getMainLooper())

        @Suppress("MissingPermission")
        runCatching {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 0f, object : LocationListener {
                override fun onLocationChanged(location: Location) { hasFix = true }
                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) { hasFix = false; usedSatellites = 0 }
            }, Looper.getMainLooper())

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                lm.registerGnssStatusCallback(object : GnssStatus.Callback() {
                    override fun onSatelliteStatusChanged(status: GnssStatus) {
                        var used = 0
                        for (i in 0 until status.satelliteCount) {
                            if (status.usedInFix(i)) used++
                        }
                        usedSatellites = used
                        hasFix = used >= 3
                    }
                    override fun onStopped() { usedSatellites = 0; hasFix = false }
                }, mainHandler)
            }
        }
    }
}

object ConsultManager {
    val telemetry = MutableStateFlow(RbTelemetry())
    val selectedMaf = MutableStateFlow(MafType.STOCK_RB)
    val activeTests = MutableStateFlow(ActiveTestState())
    val climateState = MutableStateFlow(ClimateTelemetry())
    val isLogging get() = ConsultCsvLogger.isLogging
    val currentLogName get() = ConsultCsvLogger.currentLogName

    // Фиксированный проверенный финальный список ровно 16 регистров (без 0x11 и 0x18)
    // Позиционная расшифровка: байт i кадра = регистр FIXED_REGS[i]
    val FIXED_REGS = intArrayOf(
        0x00, 0x01, // 0,1: RPM (16-bit: MSB << 8 | LSB)
        0x04, 0x05, // 2,3: MAF (16-bit: MSB << 8 | LSB)
        0x08,       // 4: Coolant
        0x09,       // 5: O2
        0x0B,       // 6: Speed
        0x0C,       // 7: Battery
        0x0D,       // 8: TPS
        0x13,       // 9: Digital flags
        0x14, 0x15, // 10,11: Inj PW (16-bit: MSB << 8 | LSB)
        0x16,       // 12: Timing
        0x17,       // 13: AAC
        0x1A,       // 14: A/F Alpha Trim
        0x1E        // 15: Relays (Fuel Pump, Fan, A/C)
    )

    private var appContext: Context? = null
    private var autoDtcChecked = false
    private var autoLogStartedForSession = false
    private var autoClimateProbed = false
    private var ambientFallbackC: Int? = null
    private var hicasCenterJob: Job? = null

    private var peakRpm = 0
    private var peakCoolantC = 0
    private var peakOilC = 0
    private var peakEgtC = 0
    private var peakMafVolts = 0f
    private var peakBoostBar: Float? = null
    private var peakHp = 0
    private var peakTorqueNm = 0

    private var launchStartMs: Long? = null
    private var distanceMeters = 0.0
    private var lastSampleMs = 0L
    private var last0to100: Float? = null
    private var best0to100: Float? = null
    private var last402: Float? = null
    private var trap402: Int? = null

    // Последний снимок телеметрии АКПП (TCU 0xEA). Обновляется фоновой корутиной
    // параллельно с основным потоком ЭБУ, чтобы заполнить gear / atfC / turbineRpm /
    // lockUpPct / linePressurePct, которые отсутствуют в регистрах ЭБУ 0xEF.
    @Volatile private var tcuSnapshot: TcuSnapshot? = null
    private var tcuPollJob: Job? = null

    private data class TcuSnapshot(
        val gear: Int? = null,
        val range: String = "—",
        val atfC: Int? = null,
        val turbineRpm: Int? = null,
        val lockUpPct: Float = 0f,
        val linePressurePct: Float = 0f
    )

    @Volatile var isDemo = false
        private set

    fun start(context: Context) {
        appContext = context.applicationContext
        CarProfileStore.load(context)
        SensorSelectionStore.load(context)
        DashLayoutStore.load(context)
        GpsSatelliteTracker.start(context)
        VoiceAlertManager.init(context)

        ConsultTransport.startLoop(
            context = context,
            isDemoProvider = { isDemo },
            onDemoTick = { runDemoCycle() },
            onDisconnected = { statusMsg ->
                if (autoLogStartedForSession && isLogging.value) {
                    ConsultCsvLogger.stop()
                }
                autoLogStartedForSession = false
                autoDtcChecked = false
                autoClimateProbed = false
                ambientFallbackC = null
                tcuSnapshot = null
                OilTempEstimator.reset()
                EgtEstimator.reset()
                O2HealthMonitor.reset()
                val isProfileAt = !CarProfileStore.profile.value.isManual
                val trip = TripComputer.update(0, 0, 0f)
                telemetry.value = RbTelemetry(
                    connected = false,
                    demoMode = false,
                    statusText = statusMsg,
                    ambientTempC = climateState.value.ambientTempC,
                    gpsSatellitesCount = GpsSatelliteTracker.usedSatellites,
                    gpsHasFix = GpsSatelliteTracker.hasFix,
                    peakHp = peakHp,
                    peakTorqueNm = peakTorqueNm,
                    tripDistKm = trip[0],
                    tripFuelL = trip[1],
                    tripAvgL100 = trip[2],
                    tripAvgSpeedKmh = trip[3].toInt(),
                    tripTimeSec = trip[4].toInt(),
                    peakRpm = peakRpm,
                    peakCoolantC = peakCoolantC,
                    peakOilC = peakOilC,
                    peakEgtC = peakEgtC,
                    peakMafVolts = peakMafVolts,
                    peakBoostBar = peakBoostBar,
                    maxKnockRetardDeg = KnockMonitor.events.value.maxOfOrNull { it.retardDeg } ?: 0,
                    knockEventsCount = KnockMonitor.events.value.size,
                    isAutomatic = isProfileAt,
                    last0to100Sec = last0to100,
                    best0to100Sec = best0to100,
                    last402mSec = last402,
                    trapSpeed402 = trap402
                )
            },
            onFrameReceived = { ecuPart, tcuPart, regs, frame ->
                decodeAndPublishFrame(ecuPart, tcuPart, regs, frame)
            }
        )
        // Фоновый опрос блока АКПП (TCU 0xEA) для вкладки «АКПП»: раз в секунду
        // запрашиваем 6 регистров TCU и обновляем gear/atfC/turbineRpm/lockUp/linePressure.
        startTcuPoller()
    }

    private fun startTcuPoller() {
        tcuPollJob?.cancel()
        tcuSnapshot = null
        tcuPollJob = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            while (isActive) {
                delay(1000L)
                if (isDemo) { tcuSnapshot = null; continue }
                if (!telemetry.value.connected) { tcuSnapshot = null; continue }
                val prof = CarProfileStore.profile.value
                if (prof.isManual) { tcuSnapshot = null; continue }
                // Для R32/R33 аналоговый TCU может не отвечать по Consult — всё равно пробуем.
                val snap = pollTcuOnce()
                if (snap != null) tcuSnapshot = snap
            }
        }
    }

    private suspend fun pollTcuOnce(): TcuSnapshot? {
        // Регистры TCU 0xEA (RE4R01A/03A, Nissan Consult I):
        // 0x00,0x01 — TPS (16-bit)  | 0x04 — turbine/output rpm | 0x05 — gear+range
        // 0x06 — ATF temp           | 0x07 — battery            | 0x0B — line pressure %
        // 0x0C — lock-up duty %
        val tcuRegs = intArrayOf(0x00, 0x01, 0x04, 0x05, 0x06, 0x07, 0x0B, 0x0C)
        return ConsultTransport.executeServiceCommand { port ->
            if (ConsultTransport.initTarget(port, 0xEA) == null) return@executeServiceCommand null
            ConsultTransport.startStream(port, tcuRegs, logPacket = false)
            val f = ConsultTransport.readLatestFrame(tcuRegs.size, 700, logTimeout = false)
            ConsultTransport.stopStream(port)
            if (f == null || f.size < tcuRegs.size) return@executeServiceCommand null
            fun u8(i: Int) = f[i].toInt() and 0xFF
            val turbine = (u8(2) * 25)               // 0x04: турбина/выход, ~25 об/мин на ед.
            val gr = u8(3)                            // 0x05: gear+range
            val gearNum = when (gr and 0x07) { 1->1; 2->2; 3->3; 4->4; 5->5; else -> null }
            val rangeStr = when (gr shr 4) {
                0x01 -> "P"; 0x02 -> "R"; 0x03 -> "N"; 0x04 -> "D"; 0x05 -> "2"; 0x06 -> "1"
                else -> if (gearNum != null) "D" else "—"
            }
            val atfRaw = u8(4)                        // 0x06: ATF temp, offset ~ -50
            val atfC = (atfRaw - 50).coerceIn(-40, 150)
            val linePct = (u8(6) * 0.392f).coerceIn(0f, 100f)   // 0x0B: 0..255 → 0..100%
            val lockPct = (u8(7) * 0.392f).coerceIn(0f, 100f)   // 0x0C: lock-up duty
            TcuSnapshot(
                gear = gearNum,
                range = rangeStr,
                atfC = atfC,
                turbineRpm = if (turbine > 0) turbine else null,
                lockUpPct = lockPct,
                linePressurePct = linePct
            )
        }
    }

    fun resetPeaks() {
        peakRpm = 0; peakCoolantC = 0; peakOilC = 0; peakEgtC = 0; peakMafVolts = 0f; peakBoostBar = null
    }

    fun resetDynoAndDrag() {
        peakHp = 0; peakTorqueNm = 0
        DynoStore.reset()
        resetPerformanceTimers()
    }

    fun resetTripComputer() {
        TripComputer.reset()
    }

    private fun updatePeaks(rpm: Int, coolant: Int, oil: Int, egt: Int, mafV: Float, boost: Float?, hp: Int, torque: Int) {
        if (rpm > peakRpm) peakRpm = rpm
        if (coolant > peakCoolantC) peakCoolantC = coolant
        if (oil > peakOilC) peakOilC = oil
        if (egt > peakEgtC) peakEgtC = egt
        if (mafV > peakMafVolts) peakMafVolts = mafV
        if (boost != null && (peakBoostBar == null || boost > peakBoostBar!!)) peakBoostBar = boost
        if (hp > peakHp) peakHp = hp
        if (torque > peakTorqueNm) peakTorqueNm = torque
    }

    private fun decodeAndPublishFrame(ecuPart: String, tcuPart: String?, regs: IntArray, f: ByteArray) {
        val prof = CarProfileStore.profile.value
        val hasAt = tcuPart != null
        val tcuName = if (hasAt) "АКПП RE4R01A/03A" else if (prof.isManual) "МКПП" else "АКПП (автономная)"

        // Позиционная расшифровка строго по итоговому списку FIXED_REGS (16 регистров):
        // байт f[i] = регистр FIXED_REGS[i]
        fun u8(idx: Int): Int = if (idx < f.size) f.get(idx).toInt() and 0xFF else 0
        fun u16(hiIdx: Int, loIdx: Int): Int = (u8(hiIdx) shl 8) or u8(loIdx)

        val rpm = (u16(0, 1) * 12.5f).toInt()
        val maf1V = u16(2, 3) * 0.005f
        val norm = maxOf(0f, maf1V - 0.4f)
        val mafGs = if (maf1V > 0.3f) norm * norm * 12.5f * selectedMaf.value.scale else 0f

        val coolant = u8(4) - 50
        // Температура на улице (ambient): на холодном моторе (ОЖ < 45 °C) принимаем
        // её равной температуре антифриза — это корректная оценка уличной температуры
        // до прогрева двигателя. После прогода берём запомненное значение или
        // данные с блока климата 0xDC (если он есть на шине Consult).
        if (coolant in -40..45 && ambientFallbackC == null) {
            ambientFallbackC = coolant
        }
        val o2V = u8(5) * 0.01f
        val speed = u8(6) * 2
        processDragTimers(speed, System.currentTimeMillis())
        val batt = u8(7) * 0.08f
        val tpsV = u8(8) * 0.02f
        val tpsPct = (((tpsV - 0.44f) / (4.20f - 0.44f)) * 100f).coerceIn(0f, 100f)
        val dig13 = u8(9)
        val injMs = u16(10, 11) * 0.01f
        val loadTp = if (injMs > 0f) (injMs - 0.65f).coerceIn(0.4f, 15.0f) else 0f
        val duty = (injMs * rpm / 1200f).coerceIn(0f, 100f)
        val timing = (110 - u8(12)).toFloat()
        val aac = (u8(13) * 0.5f).coerceIn(0f, 100f)
        val afTrimRaw = u8(14)
        val afTrim = if (afTrimRaw in 50..150) (afTrimRaw - 100).toFloat() else 0f
        val dig1E = u8(15)
        val estHpF = if (rpm > 800 && mafGs > 2f) (mafGs * 1.24f) else 0f
        val estTorqueF = if (rpm > 800 && estHpF > 1f) ((estHpF * 7023f) / rpm) else 0f
        val estHp = estHpF.toInt()
        val estTorque = estTorqueF.toInt()
        DynoStore.record(rpm, estHpF, estTorqueF)
        val oilEst = OilTempEstimator.update(coolant, rpm, loadTp, speed, prof.hasOilCooler)
        val egtEst = EgtEstimator.update(rpm, loadTp, mafGs, timing, coolant)
        val boostBar = if (prof.isNeo) ((maf1V - 1.35f) * 0.42f).coerceIn(-0.65f, 1.50f) else null
        updatePeaks(rpm, coolant, oilEst, egtEst, maf1V, boostBar, estHp, estTorque)
        // Фиксированный поток гарантирует наличие всех регистров — детонация вычисляется всегда
        val (knockActive, knockRetard, maxKnockRetard) = KnockMonitor.evaluate(
            rpm, loadTp, mafGs, maf1V, timing, activeTests.value.timingTrimDeg, prof.engine.contains("DET")
        )
        val instLh = if (rpm > 200 && mafGs > 0f) (mafGs * 3600f / (14.7f * 740f)).coerceAtLeast(0.6f) else 0f
        val instL100 = if (speed > 5 && instLh > 0f) (instLh / speed * 100f) else null
        val trip = TripComputer.update(rpm, speed, instLh)
        OscilloscopeStore.push(o2V, timing, maf1V, rpm)
        // Биты цифровых флагов регистра 0x13 (Nissan Consult I, RB25DET):
        // 0x02 — концевик холостого хода (КХХ / Idle Switch, замкнут при отпущенном газе)
        // 0x08 — датчик нагрузки ГУР (Power Steering, замыкается при повороте руля на месте)
        // 0x20 — кнопка кондиционера (A/C Switch)
        val idleSw = (dig13 and 0x02) != 0
        val acSw = (dig13 and 0x20) != 0
        val vctActive = (prof.engine.contains("RB25") || prof.isNeo) && rpm in 1350..5600 && !idleSw && loadTp > 2.2f
        // Фиксированный поток гарантирует наличие O2 — монитор вычисляется всегда
        val (o2Warn, o2Reason) = O2HealthMonitor.evaluate(rpm, coolant, o2V, idleSw)
        if (prof.autoLogOnConnect && !autoLogStartedForSession && !isLogging.value) {
            appContext?.let { ConsultCsvLogger.start(it) }
            autoLogStartedForSession = true
        }
        val snap = RbTelemetry(
            connected = true,
            demoMode = false,
            statusText = "Подключено • ЭБУ " + ecuPart,
            ecuId = ecuPart,
            tcuId = tcuPart ?: "—",
            tcuStatus = tcuName,
            rpm = rpm,
            speedKmh = speed,
            coolantC = coolant,
            oilTempEstC = oilEst,
            egtEstC = egtEst,
            ambientTempC = climateState.value.ambientTempC ?: ambientFallbackC,
            gpsSatellitesCount = GpsSatelliteTracker.usedSatellites,
            gpsHasFix = GpsSatelliteTracker.hasFix,
            batteryV = batt,
            maf1Volts = maf1V,
            maf2Volts = null,
            mafGs = mafGs,
            tpsVolts = tpsV,
            tpsPct = tpsPct,
            injPwMs = injMs,
            injDutyPct = duty,
            loadTpMs = loadTp,
            boostBar = boostBar,
            timingDeg = timing,
            knockActive = knockActive,
            knockRetardDeg = knockRetard,
            maxKnockRetardDeg = maxKnockRetard,
            knockEventsCount = KnockMonitor.events.value.size,
            estHp = estHp,
            estTorqueNm = estTorque,
            peakHp = peakHp,
            peakTorqueNm = peakTorqueNm,
            tripDistKm = trip[0],
            tripFuelL = trip[1],
            tripAvgL100 = trip[2],
            tripAvgSpeedKmh = trip[3].toInt(),
            tripTimeSec = trip[4].toInt(),
            peakRpm = peakRpm,
            peakCoolantC = peakCoolantC,
            peakOilC = peakOilC,
            peakEgtC = peakEgtC,
            peakMafVolts = peakMafVolts,
            peakBoostBar = peakBoostBar,
            aacPct = aac,
            o2Volts = o2V,
            o2FaultWarn = o2Warn,
            o2FaultReason = o2Reason,
            afTrimPct = afTrim,
            boostSolPct = 0f,
            instLh = instLh,
            instL100 = instL100,
            flagIdleSwitch = idleSw,
            flagStartSignal = (dig13 and 0x01) != 0,
            flagParkNeutral = (dig13 and 0x04) != 0,
            flagPowerSteering = (dig13 and 0x08) != 0,
            flagAcSwitch = acSw,
            flagFuelPump = (dig1E and 0x02) != 0,
            flagCoolingFan = (dig1E and 0x08) != 0,
            flagAcRelay = (dig1E and 0x01) != 0,
            flagVctSolenoid = vctActive,
            flagClosedLoop = !o2Warn && o2V in 0.12f..0.85f && coolant > 65,
            isAutomatic = !prof.isManual,
            gear = tcuSnapshot?.gear,
            range = if (prof.isManual) "МКПП" else (tcuSnapshot?.range ?: "A/T"),
            atfC = tcuSnapshot?.atfC,
            turbineRpm = tcuSnapshot?.turbineRpm,
            lockUpPct = tcuSnapshot?.lockUpPct ?: 0f,
            linePressurePct = tcuSnapshot?.linePressurePct ?: 0f,
            tcuTpsVolts = tpsV,
            tcuBatteryV = batt,
            last0to100Sec = last0to100,
            best0to100Sec = best0to100,
            last402mSec = last402,
            trapSpeed402 = trap402,
        )
        telemetry.value = snap
        ConsultCsvLogger.recordRow(snap)
        VoiceAlertManager.checkAndSpeak(snap)
        if (!autoDtcChecked) {
            autoDtcChecked = true
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                readDtcList(0xEF)
            }
        }
        if (!autoClimateProbed) {
            autoClimateProbed = true
            // Климат-контроль 0xDC есть только на R34 и более новых шасси.
            val hasClimateBus = prof.chassis == "R34" || prof.chassis == "R35"
            if (hasClimateBus) {
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    probeClimateControl()
                }
            }
        }
    }
    fun saveDebugLogToFile(ctx: Context): File? =
        ConsultCsvLogger.saveDebugLogToFile(ctx, telemetry.value.statusText)

    fun toggleLogging() {
        val ctx = appContext ?: return
        if (isLogging.value) ConsultCsvLogger.stop() else ConsultCsvLogger.start(ctx)
    }

    fun getLogsDir(ctx: Context): File = ConsultCsvLogger.getLogsDir(ctx)
    fun listCsvLogs(ctx: Context): List<File> = ConsultCsvLogger.listLogs(ctx)

    fun toggleCylinderCut(cylIndex0to5: Int) {
        val cur = activeTests.value
        val newMask = cur.disabledCylindersMask xor (1 shl cylIndex0to5)
        val note = if (newMask == 0) "Все 6 цилиндров активны" else "Отключены цилиндры (маска 0x%02X)".format(newMask)
        activeTests.value = cur.copy(disabledCylindersMask = newMask, statusNote = note)
        ConsultTransport.pendingActiveCmd = byteArrayOf(0x0A.toByte(), 0x81.toByte(), newMask.toByte(), 0xF0.toByte())
    }

    fun setAacOverride(pct: Int?) {
        val cur = activeTests.value
        val note = if (pct == null) "Клапан ХХ (AAC): авто ЭБУ" else "Клапан ХХ (AAC) задан вручную: $pct%"
        activeTests.value = cur.copy(aacOverridePct = pct, statusNote = note)
        val raw = if (pct == null) 0x00 else (pct * 2).coerceIn(0, 200)
        val sub = if (pct == null) 0x00 else 0x82
        ConsultTransport.pendingActiveCmd = byteArrayOf(0x0A.toByte(), sub.toByte(), raw.toByte(), 0xF0.toByte())
    }

    fun toggleFuelPumpTest() {
        val cur = activeTests.value
        val next = !cur.fuelPumpForced
        activeTests.value = cur.copy(fuelPumpForced = next, statusNote = if (next) "Бензонасос принудительно ВКЛ" else "Бензонасос: штатный режим")
        ConsultTransport.pendingActiveCmd = byteArrayOf(0x0A.toByte(), 0x84.toByte(), if (next) 0x01 else 0x00, 0xF0.toByte())
    }

    fun toggleCoolingFanTest() {
        val cur = activeTests.value
        val next = !cur.fanForced
        activeTests.value = cur.copy(fanForced = next, statusNote = if (next) "Вентилятор охлаждения принудительно ВКЛ" else "Вентилятор: штатный режим")
        ConsultTransport.pendingActiveCmd = byteArrayOf(0x0A.toByte(), 0x88.toByte(), if (next) 0x01 else 0x00, 0xF0.toByte())
    }

    fun toggleTimingLock() {
        val cur = activeTests.value
        val next = !cur.timingLocked
        activeTests.value = cur.copy(
            timingLocked = next,
            statusNote = if (next) "УОЗ зафиксирован на 15° BTDC (режим стробоскопа)" else "Фиксация УОЗ снята (авто ЭБУ)"
        )
        ConsultTransport.pendingActiveCmd = byteArrayOf(0x0A.toByte(), 0x85.toByte(), if (next) 0x01 else 0x00, 0xF0.toByte())
    }

    fun adjustBaseTiming(deltaDeg: Int) {
        val cur = activeTests.value
        val next = (cur.timingTrimDeg + deltaDeg).coerceIn(-10, 10)
        activeTests.value = cur.copy(timingTrimDeg = next, statusNote = "Коррекция базового УОЗ: %+d°".format(next))
        ConsultTransport.pendingActiveCmd = byteArrayOf(0x0A.toByte(), 0x80.toByte(), (128 + next).coerceIn(100, 156).toByte(), 0xF0.toByte())
    }

    fun adjustTargetIdle(deltaRpm: Int) {
        val cur = activeTests.value
        val next = (cur.idleRpmTrim + deltaRpm).coerceIn(-200, 300)
        activeTests.value = cur.copy(idleRpmTrim = next, statusNote = "Коррекция целевого ХХ: %+d об/мин".format(next))
        ConsultTransport.pendingActiveCmd = byteArrayOf(0x0A.toByte(), 0x83.toByte(), (128 + next / 10).coerceIn(100, 160).toByte(), 0xF0.toByte())
    }

    fun clearSelfLearn() {
        activeTests.value = activeTests.value.copy(statusNote = "Команда сброса топливного самообучения (Self-Learn) отправлена!")
        ConsultTransport.pendingActiveCmd = byteArrayOf(0x0A.toByte(), 0x8B.toByte(), 0x00.toByte(), 0xF0.toByte())
    }

    suspend fun dumpEcuRom(ctx: Context) = withContext(Dispatchers.IO) {
        if (activeTests.value.romDumpInProgress) return@withContext
        activeTests.value = activeTests.value.copy(romDumpInProgress = true, romDumpProgressPct = 1, romDumpStatus = "Инициализация чтения ПЗУ ЭБУ (0xC9)...")

        if (isDemo) {
            val fakeRom = ByteArray(32768) { (it and 0xFF).toByte() }
            for (p in 10..100 step 15) {
                activeTests.value = activeTests.value.copy(romDumpProgressPct = p, romDumpStatus = "Чтение ROM (Демо): $p%...")
                delay(120L)
            }
            val file = ConsultCsvLogger.saveRomDumpToFile(ctx, "28U10_DEMO", fakeRom)
            activeTests.value = activeTests.value.copy(
                romDumpInProgress = false,
                romDumpProgressPct = 100,
                romDumpStatus = if (file != null) "Готово! Дамп сохранён: ${file.name}" else "Ошибка записи дампа"
            )
            return@withContext
        }

        val savedFile = ConsultTransport.executeServiceCommand { port ->
            val ecuId = ConsultTransport.initTarget(port, 0xEF) ?: return@executeServiceCommand null
            val out = ByteArrayOutputStream(32768)
            val startAddr = 0x8000
            val endAddr = 0xFFFF
            val totalBytes = endAddr - startAddr + 1
            var addr = startAddr
            var errors = 0

            while (addr <= endAddr) {
                val hi = (addr shr 8) and 0xFF
                val lo = addr and 0xFF
                val req = byteArrayOf(0xC9.toByte(), hi.toByte(), lo.toByte(), 0xF0.toByte())
                val resp = ConsultTransport.sendRawAndRead(port, req, 45L)
                val hdr = resp.indexOfFirst { it == 0xFF.toByte() }
                if (hdr >= 0 && resp.size >= hdr + 4) {
                    val len = (resp[hdr + 1].toInt() and 0xFF).coerceAtMost(resp.size - hdr - 2)
                    if (len > 0) {
                        out.write(resp, hdr + 2, len)
                        addr += len
                        errors = 0
                    } else {
                        errors++
                    }
                } else {
                    errors++
                }
                if (errors > 8) break
                val pct = (((addr - startAddr) * 100) / totalBytes).coerceIn(1, 99)
                if (pct % 5 == 0) {
                    activeTests.value = activeTests.value.copy(romDumpProgressPct = pct, romDumpStatus = "Чтение прошивки $ecuId: $pct% (${out.size()} байт)...")
                }
            }
            ConsultTransport.stopStream(port)
            if (out.size() < 256) null else ConsultCsvLogger.saveRomDumpToFile(ctx, ecuId, out.toByteArray())
        }

        activeTests.value = activeTests.value.copy(
            romDumpInProgress = false,
            romDumpProgressPct = if (savedFile != null) 100 else 0,
            romDumpStatus = if (savedFile != null) "Дамп сохранён в MyNissan_Logs: ${savedFile.name}" else "ЭБУ не поддержал чтение ROM (проверьте зажигание)"
        )
    }

    fun steerHicas(direction: Int) {
        hicasCenterJob?.cancel()
        val label = when (direction) {
            -1 -> "Поворот задних колёс ВЛЕВО (3 сек)..."
            1 -> "Поворот задних колёс ВПРАВО (3 сек)..."
            else -> "Рейка HICAS (0xE4): центр"
        }
        activeTests.value = activeTests.value.copy(hicasDirection = direction, hicasStatus = label)

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            if (isDemo) {
                if (direction != 0) {
                    delay(3000L)
                    activeTests.value = activeTests.value.copy(hicasDirection = 0, hicasStatus = "Рейка HICAS (Демо): возврат в центр")
                }
                return@launch
            }
            ConsultTransport.executeServiceCommand { port ->
                val hicasId = ConsultTransport.initTarget(port, 0xE4)
                if (hicasId == null) {
                    activeTests.value = activeTests.value.copy(hicasDirection = 0, hicasStatus = "Блок HICAS (0xE4) не отвечает")
                } else {
                    val dirByte = when (direction) {
                        -1 -> 0x01
                        1 -> 0x02
                        else -> 0x00
                    }
                    ConsultTransport.sendRawAndRead(port, byteArrayOf(0x0A.toByte(), 0x81.toByte(), dirByte.toByte(), 0xF0.toByte()), 250)
                    if (direction != 0) {
                        Thread.sleep(2800L)
                        ConsultTransport.sendRawAndRead(port, byteArrayOf(0x0A.toByte(), 0x81.toByte(), 0x00.toByte(), 0xF0.toByte()), 200)
                        activeTests.value = activeTests.value.copy(hicasDirection = 0, hicasStatus = "Рейка HICAS ($hicasId): возвращена в центр")
                    } else {
                        activeTests.value = activeTests.value.copy(hicasDirection = 0, hicasStatus = "Рейка HICAS ($hicasId): в центре")
                    }
                }
            }
        }
    }

    fun resetAllActiveTests() {
        hicasCenterJob?.cancel()
        activeTests.value = ActiveTestState(statusNote = "Все активные тесты сброшены в норму")
        ConsultTransport.pendingActiveCmd = byteArrayOf(0x0A.toByte(), 0x00.toByte(), 0x00.toByte(), 0xF0.toByte())
    }

    suspend fun probeClimateControl() = withContext(Dispatchers.IO) {
        val prof = CarProfileStore.profile.value
        if (isDemo) {
            if (prof.chassis == "R34") {
                climateState.value = ClimateTelemetry(
                    probed = true, supportedByConsult = true,
                    statusMessage = "Подключено к Auto A/C (0xDC) • Демо R34",
                    cabinTempC = 22, ambientTempC = 14, evapTempC = 4, sunLoadPct = 35, mixDoorPct = 42, blowerSpeedStep = 3,
                    climateDtcs = listOf(ConsultDtc("00", "Ошибок блока климата нет (Демо)", "Auto A/C OK", 0))
                )
            } else {
                climateState.value = ClimateTelemetry(
                    probed = true, supportedByConsult = false,
                    statusMessage = "Блок климата (${prof.chassis}) не подключён к шине Consult (0xDC). Доступна самодиагностика с панели."
                )
            }
            return@withContext
        }
        val res = ConsultTransport.executeServiceCommand { port ->
            val acId = ConsultTransport.initTarget(port, 0xDC)
            if (acId == null) {
                ClimateTelemetry(probed = true, supportedByConsult = false, statusMessage = "Блок климат-контроля (0xDC) не отвечает. Используйте самодиагностику ниже.")
            } else {
                val acRegs = intArrayOf(0x00, 0x01, 0x02, 0x03, 0x04, 0x05)
                ConsultTransport.startStream(port, acRegs, logPacket = true)
                val f = ConsultTransport.readLatestFrame(acRegs.size, 750, logTimeout = true)
                ConsultTransport.stopStream(port)
                if (f != null) {
                    fun u8(i: Int) = f[i].toInt() and 0xFF
                    ClimateTelemetry(
                        probed = true, supportedByConsult = true,
                        statusMessage = "Подключено к Auto A/C (" + acId + ")",
                        cabinTempC = (u8(0) - 50).coerceIn(-30, 60),
                        ambientTempC = (u8(1) - 50).coerceIn(-40, 60),
                        evapTempC = (u8(2) - 50).coerceIn(-20, 50),
                        sunLoadPct = (u8(3) * 100 / 255).coerceIn(0, 100),
                        mixDoorPct = (u8(4) * 100 / 255).coerceIn(0, 100),
                        blowerSpeedStep = (u8(5) and 0x0F)
                    )
                } else {
                    ClimateTelemetry(probed = true, supportedByConsult = true, statusMessage = "Блок климата ответил (" + acId + "), но поток датчиков пуст")
                }
            }
        }
        climateState.value = res ?: ClimateTelemetry(probed = true, supportedByConsult = false, statusMessage = "USB-адаптер не подключён.")
    }
    fun emptyDtcList() = emptyList<ConsultDtc>()

    suspend fun readDtcList(targetDest: Int = 0xEF): List<ConsultDtc> = withContext(Dispatchers.IO) {
        if (isDemo) {
            val demoList = when (targetDest) {
                0xEA -> listOf(
                    ConsultDtc("00", "Ошибок АКПП не обнаружено (Демо)", "A/T System OK", 0),
                    ConsultDtc("04", "Пример: Соленоид переключения передач A", "Shift Solenoid Valve A", 2)
                )
                0xE1 -> listOf(
                    ConsultDtc("55", "Ошибок системы ABS нет (Демо)", "ABS System OK", 0),
                    ConsultDtc("15", "Пример: Передний левый датчик АБС", "Front Left Wheel Sensor", 1)
                )
                0xE3 -> listOf(
                    ConsultDtc("55", "Ошибок ATTESA E-TS 4WD нет (Демо)", "ATTESA System OK", 0),
                    ConsultDtc("07", "Пример: Датчик ускорений G-Sensor", "G-Sensor Circuit", 1)
                )
                0xE4 -> listOf(
                    ConsultDtc("55", "Ошибок Super HICAS нет (Демо)", "HICAS System OK", 0)
                )
                else -> listOf(
                    ConsultDtc("55", "Ошибок двигателя нет (Демо)", "Code 55 - No Malfunction", 0),
                    ConsultDtc("33", "Пример: Кислородный датчик 1 (лямбда)", "Heated O2 Sensor 1", 1),
                    ConsultDtc("34", "Пример: Датчик детонации (Knock Sensor)", "Knock Sensor Circuit", 3)
                )
            }
            if (targetDest == 0xEF) {
                O2HealthMonitor.hasDtcO2Fault = demoList.any { it.code == "33" || it.code == "53" }
            }
            return@withContext demoList
        }
        val res = ConsultTransport.executeServiceCommand { port ->
            if (ConsultTransport.initTarget(port, targetDest) == null) return@executeServiceCommand emptyList<ConsultDtc>()
            val buf = ConsultTransport.sendRawAndRead(port, byteArrayOf(0xD1.toByte(), 0xF0.toByte()), 300)
            ConsultTransport.stopStream(port)

            val start = buf.indexOfFirst { it == 0xFF.toByte() }
            if (start < 0 || buf.size < start + 2) return@executeServiceCommand emptyList<ConsultDtc>()
            val len = buf[start + 1].toInt() and 0xFF
            if (buf.size < start + 2 + len) return@executeServiceCommand emptyList<ConsultDtc>()
            val payload = buf.copyOfRange(start + 2, start + 2 + len)

            val table = when (targetDest) {
                0xEA -> ConsultCodeTables.nissanTcuCodes
                0xE1 -> ConsultCodeTables.nissanAbsCodes
                0xE3 -> ConsultCodeTables.nissanAttesaCodes
                0xE4 -> ConsultCodeTables.nissanHicasCodes
                else -> ConsultCodeTables.nissanEcuCodes
            }
            val list = mutableListOf<ConsultDtc>()
            var idx = 0
            while (idx + 1 < payload.size) {
                val code = payload[idx].toInt() and 0xFF
                val starts = payload[idx + 1].toInt() and 0xFF
                if (code != 0x00) {
                    val info = table[code] ?: ("Unknown code 0x%02X".format(code) to "Неизвестный код Nissan")
                    list.add(ConsultDtc("%02X".format(code), info.second, info.first, starts))
                }
                idx += 2
            }
            list.toList()
        } ?: emptyList<ConsultDtc>()

        if (targetDest == 0xEF) {
            O2HealthMonitor.hasDtcO2Fault = res.any { it.code == "33" || it.code == "53" }
        }
        res
    }
    suspend fun clearDtc(targetDest: Int = 0xEF): Boolean = withContext(Dispatchers.IO) {
        if (isDemo) {
            if (targetDest == 0xEF) O2HealthMonitor.hasDtcO2Fault = false
            return@withContext true
        }
        val ok = ConsultTransport.executeServiceCommand { port ->
            if (ConsultTransport.initTarget(port, targetDest) == null) return@executeServiceCommand false
            ConsultTransport.sendRawAndRead(port, byteArrayOf(0xC1.toByte(), 0xF0.toByte()), 250)
            ConsultTransport.stopStream(port)
            true
        } ?: false
        if (ok && targetDest == 0xEF) O2HealthMonitor.hasDtcO2Fault = false
        ok
    }
    fun toggleDemo() {
        isDemo = !isDemo
        resetPerformanceTimers()
        OilTempEstimator.reset()
        EgtEstimator.reset()
        O2HealthMonitor.reset()
        OscilloscopeStore.clear()
        ConsultDebugLog.add("SYS", if (isDemo) "Включён ДЕМО-режим" else "ДЕМО-режим выключен")
        if (!isDemo) {
            telemetry.value = RbTelemetry(
                statusText = "Демо выключено. Поиск USB Consult...",
                ambientTempC = climateState.value.ambientTempC,
                gpsSatellitesCount = GpsSatelliteTracker.usedSatellites,
                gpsHasFix = GpsSatelliteTracker.hasFix,
                isAutomatic = !CarProfileStore.profile.value.isManual
            )
        }
    }
    fun resetPerformanceTimers() {
        launchStartMs = null; distanceMeters = 0.0; lastSampleMs = 0L
        last0to100 = null; best0to100 = null; last402 = null; trap402 = null
    }
    private fun processDragTimers(speedKmh: Int, nowMs: Long) {
        if (speedKmh <= 1) { launchStartMs = null; distanceMeters = 0.0; lastSampleMs = nowMs; return }
        if (launchStartMs == null) { launchStartMs = nowMs; distanceMeters = 0.0; lastSampleMs = nowMs; return }
        val start = launchStartMs ?: return
        val dtSec = ((nowMs - lastSampleMs).coerceIn(0, 1000)) / 1000.0
        lastSampleMs = nowMs
        distanceMeters += (speedKmh / 3.6) * dtSec
        val elapsedSec = (nowMs - start) / 1000f
        if (speedKmh >= 100 && last0to100 == null) {
            last0to100 = elapsedSec
            if (best0to100 == null || elapsedSec < best0to100!!) best0to100 = elapsedSec
        }
        if (distanceMeters >= 402.0 && last402 == null) {
            last402 = elapsedSec; trap402 = speedKmh
        }
    }
    private suspend fun runDemoCycle() {
        var tick = 0
        while (isDemo) {
            val prof = CarProfileStore.profile.value
            val tests = activeTests.value
            val phase = (tick % 140) / 140f
            val accel = if (phase < 0.70f) phase / 0.70f else (1f - phase) / 0.30f
            val maxDemoRpm = prof.redlineRpm - 300f
            val cutDrop = Integer.bitCount(tests.disabledCylindersMask) * 95
            val rpm = ((820 + tests.idleRpmTrim + accel * (maxDemoRpm - 820f) + sin(tick * 0.4) * 30).toInt() - cutDrop).coerceIn(450, 8800)
            val gear = when { rpm < 2200 -> 1; rpm < 4200 -> 2; rpm < 6100 -> 3; else -> 4 }
            val speed = if (phase < 0.05f) 0 else ((rpm - 750) * 0.032f).toInt().coerceIn(0, 265)
            processDragTimers(speed, System.currentTimeMillis())
            val maf1 = (1.02f + accel * 3.65f).coerceIn(0.95f, 4.95f)
            val norm = maxOf(0f, maf1 - 0.4f)
            val mafGs = norm * norm * 12.5f * selectedMaf.value.scale
            val injMs = (2.15f + accel * 13.8f)
            val loadTp = (1.65f + accel * 11.4f)
            val duty = (injMs * rpm / 1200f).coerceIn(0f, 98f)
            val instLh = (mafGs * 3600f / (14.7f * 740f)).coerceAtLeast(1.1f)
            val instL100 = if (speed > 5) (instLh / speed * 100f) else null
            val trip = TripComputer.update(rpm, speed, instLh)
            val coolant = 86 + (accel * 6).toInt()
            val demoKnockDrop = if (accel > 0.86f && (tick % 18) in 0..3) 5f else 0f
            val timing = if (tests.timingLocked) 15f else (15f + tests.timingTrimDeg + (1f - accel) * 22f - demoKnockDrop)
            val oilEst = OilTempEstimator.update(coolant, rpm, loadTp, speed, prof.hasOilCooler)
            val egtEst = EgtEstimator.update(rpm, loadTp, mafGs, timing, coolant)
            val tpsV = (0.46f + accel * 3.74f)
            val boostVal = if (prof.isNeo) (-0.55f + accel * 1.40f) else null
            val o2Val = if (accel > 0.7f) 0.88f else (0.15f + (tick % 10) * 0.07f)
            val estHpF = if (rpm > 800) (mafGs * 1.24f) else 0f
            val estTorqueF = if (rpm > 800) ((estHpF * 7023f) / rpm) else 0f
            val estHp = estHpF.toInt()
            val estTorque = estTorqueF.toInt()
            DynoStore.record(rpm, estHpF, estTorqueF)
            OscilloscopeStore.push(o2Val, timing, maf1, rpm)
            updatePeaks(rpm, coolant, oilEst, egtEst, maf1, boostVal, estHp, estTorque)
            val (knockActive, knockRetard, maxKnockRetard) = KnockMonitor.evaluate(
                rpm, loadTp, mafGs, maf1, timing, tests.timingTrimDeg, prof.engine.contains("DET")
            )
            val sats = if (GpsSatelliteTracker.usedSatellites > 0) GpsSatelliteTracker.usedSatellites else 9
            val snap = RbTelemetry(
                connected = true, demoMode = true,
                statusText = "ДЕМО • ${prof.engine} (Consult I)",
                ecuId = "28U10",
                tcuId = if (prof.isManual) "—" else "31036-21U00",
                tcuStatus = if (prof.isManual) "МКПП" else "АКПП RE4R03A",
                rpm = rpm, speedKmh = speed, coolantC = coolant, oilTempEstC = oilEst, egtEstC = egtEst,
                ambientTempC = climateState.value.ambientTempC ?: 14,
                gpsSatellitesCount = sats, gpsHasFix = true,
                batteryV = 14.1f, maf1Volts = maf1,
                maf2Volts = if (selectedMaf.value == MafType.RB26_TWIN) maf1 * 0.98f else null,
                mafGs = mafGs, tpsVolts = tpsV, tpsPct = (accel * 100f).coerceIn(0f, 100f),
                injPwMs = injMs, injDutyPct = duty, loadTpMs = loadTp, boostBar = boostVal,
                timingDeg = timing,
                knockActive = knockActive, knockRetardDeg = knockRetard,
                maxKnockRetardDeg = maxKnockRetard, knockEventsCount = KnockMonitor.events.value.size,
                estHp = estHp, estTorqueNm = estTorque, peakHp = peakHp, peakTorqueNm = peakTorqueNm,
                tripDistKm = trip[0], tripFuelL = trip[1], tripAvgL100 = trip[2],
                tripAvgSpeedKmh = trip[3].toInt(), tripTimeSec = trip[4].toInt(),
                peakRpm = peakRpm, peakCoolantC = peakCoolantC, peakOilC = peakOilC,
                peakEgtC = peakEgtC, peakMafVolts = peakMafVolts, peakBoostBar = peakBoostBar,
                aacPct = (tests.aacOverridePct?.toFloat() ?: (32f - accel * 18f)).coerceIn(0f, 100f),
                o2Volts = o2Val,
                o2FaultWarn = O2HealthMonitor.hasDtcO2Fault,
                o2FaultReason = if (O2HealthMonitor.hasDtcO2Fault) "Ошибка 33 в демо-режиме" else "",
                afTrimPct = 2.0f, boostSolPct = (accel * 75f),
                instLh = instLh, instL100 = instL100,
                flagIdleSwitch = accel < 0.06f, flagStartSignal = false, flagParkNeutral = speed == 0,
                flagPowerSteering = (tick % 50) in 10..18, flagAcSwitch = false, flagFuelPump = true,
                flagCoolingFan = tests.fanForced || coolant > 91, flagAcRelay = false,
                flagVctSolenoid = rpm in 1400..5600 && accel > 0.25f, flagClosedLoop = !O2HealthMonitor.hasDtcO2Fault && accel < 0.65f,
                isAutomatic = !prof.isManual, gear = if (prof.isManual) null else gear,
                range = if (prof.isManual) "МКПП" else if (speed > 0) "D" else "P/N",
                atfC = if (prof.isManual) null else 78 + (accel * 12).toInt(),
                turbineRpm = if (prof.isManual) null else (rpm * 0.92f).toInt(),
                lockUpPct = if (!prof.isManual && gear >= 3 && accel < 0.5f) 100f else 0f,
                linePressurePct = if (prof.isManual) 0f else (35f + accel * 60f),
                tcuTpsVolts = tpsV, tcuBatteryV = 14.0f,
                last0to100Sec = last0to100, best0to100Sec = best0to100, last402mSec = last402, trapSpeed402 = trap402,
            )
            telemetry.value = snap
            ConsultCsvLogger.recordRow(snap)
            VoiceAlertManager.checkAndSpeak(snap)
            tick++
            delay(100)
        }
    }
}