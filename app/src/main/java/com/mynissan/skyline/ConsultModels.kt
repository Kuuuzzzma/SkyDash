package com.mynissan.skyline

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.sin

enum class MafType(val title: String, val scale: Float) {
    STOCK_RB("Сток RB20 / RB25", 1.0f),
    Z32_80MM("Z32 80mm (N62)", 1.65f),
    RB26_TWIN("Twin-MAF RB26DETT", 1.85f)
}

// Опрос ЭБУ по фиксированному списку FIXED_REGS — регистры из enum больше не нужны.
enum class ConsultParam {
    RPM, COOLANT, TPS, SPEED, MAF, INJ, TIMING, LOAD_TP, BATTERY, O2, AAC, SELF_LEARN, FLAGS
}

enum class DashWidgetStyle {
    DIAL, TILE
}

enum class DashGaugeType(
    val title: String,
    val shortTitle: String,
    val unit: String,
    val maxValue: Float,
    val majorStep: Float,
    val redlineStart: Float
) {
    TACHO("Тахометр (RPM + SHIFT)", "TACHO", "x1000 r/min", 10000f, 1000f, 7000f),
    SPEED("Спидометр (KM/H + KNOCK)", "NISMO", "km/h", 320f, 40f, 280f),
    COOLANT("Температура ОЖ", "WATER", "°C", 120f, 20f, 100f),
    OIL_TEMP("Температура масла", "OIL", "°C", 150f, 30f, 118f),
    EGT("Температура выхлопа EGT", "EGT", "°C", 1000f, 200f, 900f),
    BOOST("Наддув (Boost NEO)", "BOOST", "bar", 2.0f, 0.5f, 1.3f),
    MAF_VOLTS("Расходомер MAF (В)", "MAF V", "Volts", 5.0f, 1.0f, 4.8f),
    MAF_GS("Расход воздуха (г/с)", "AIRFLOW", "g/s", 400f, 100f, 350f),
    TIMING("Угол зажигания (УОЗ)", "IGN", "deg", 50f, 10f, 42f),
    INJ_PW("Время впрыска (мс)", "INJ PW", "ms", 25f, 5f, 18f),
    INJ_DUTY("Загрузка форсунок (%)", "DUTY", "%", 100f, 20f, 85f),
    LOAD_TP("Нагрузка TP (мс)", "LOAD TP", "ms", 16f, 4f, 13f),
    TPS_PCT("Дроссель TPS (%)", "TPS", "%", 100f, 20f, 95f),
    AAC_PCT("Клапан ХХ (AAC %)", "AAC", "%", 100f, 20f, 90f),
    O2_VOLTS("Лямбда-зонд (O2)", "O2", "Volts", 1.0f, 0.2f, 0.92f),
    BATTERY("Напряжение АКБ", "VOLT", "V", 16f, 4f, 15.2f),
    ATF_TEMP("Температура АКПП (ATF)", "ATF", "°C", 140f, 20f, 110f);

    fun extractValue(d: RbTelemetry): Float = when (this) {
        TACHO -> d.rpm.toFloat().coerceIn(0f, maxValue)
        SPEED -> d.speedKmh.toFloat().coerceIn(0f, maxValue)
        COOLANT -> d.coolantC.toFloat().coerceIn(0f, maxValue)
        OIL_TEMP -> d.oilTempEstC.toFloat().coerceIn(0f, maxValue)
        EGT -> d.egtEstC.toFloat().coerceIn(0f, maxValue)
        BOOST -> ((d.boostBar ?: 0f) + 0.5f).coerceIn(0f, maxValue)
        MAF_VOLTS -> d.maf1Volts.coerceIn(0f, maxValue)
        MAF_GS -> d.mafGs.coerceIn(0f, maxValue)
        TIMING -> d.timingDeg.coerceIn(0f, maxValue)
        INJ_PW -> d.injPwMs.coerceIn(0f, maxValue)
        INJ_DUTY -> d.injDutyPct.coerceIn(0f, maxValue)
        LOAD_TP -> d.loadTpMs.coerceIn(0f, maxValue)
        TPS_PCT -> d.tpsPct.coerceIn(0f, maxValue)
        AAC_PCT -> d.aacPct.coerceIn(0f, maxValue)
        O2_VOLTS -> d.o2Volts.coerceIn(0f, maxValue)
        BATTERY -> d.batteryV.coerceIn(0f, maxValue)
        ATF_TEMP -> (d.atfC ?: 0).toFloat().coerceIn(0f, maxValue)
    }

    fun formatDigital(d: RbTelemetry): String = when (this) {
        TACHO -> "${d.rpm} об/м"
        SPEED -> "${d.speedKmh} км/ч"
        COOLANT -> "${d.coolantC} °C"
        OIL_TEMP -> "${d.oilTempEstC} °C"
        EGT -> "${d.egtEstC} °C"
        BOOST -> d.boostBar?.let { "%+.2f бар".format(it) } ?: "—"
        MAF_VOLTS -> "%.2f В".format(d.maf1Volts)
        MAF_GS -> "%.0f г/с".format(d.mafGs)
        TIMING -> "%.0f°".format(d.timingDeg)
        INJ_PW -> "%.2f мс".format(d.injPwMs)
        INJ_DUTY -> "%.0f %%".format(d.injDutyPct)
        LOAD_TP -> "%.1f мс".format(d.loadTpMs)
        TPS_PCT -> "%.0f %%".format(d.tpsPct)
        AAC_PCT -> "%.0f %%".format(d.aacPct)
        O2_VOLTS -> "%.2f В".format(d.o2Volts)
        BATTERY -> "%.1f В".format(d.batteryV)
        ATF_TEMP -> d.atfC?.let { "$it °C" } ?: "—"
    }

    fun isWarning(d: RbTelemetry): Boolean = when (this) {
        TACHO -> d.rpm >= 7000
        SPEED -> d.knockActive
        COOLANT -> d.coolantC > 100
        OIL_TEMP -> d.oilTempEstC > 115
        EGT -> d.egtEstC > 920
        BOOST -> (d.boostBar ?: 0f) > 1.35f
        MAF_VOLTS -> d.maf1Volts > 4.95f
        INJ_DUTY -> d.injDutyPct > 85f
        BATTERY -> d.connected && d.batteryV in 0.1f..12.1f
        ATF_TEMP -> (d.atfC ?: 0) > 110
        else -> false
    }
}

data class DashWidgetConfig(
    val id: String,
    val type: DashGaugeType,
    val style: DashWidgetStyle,
    val xNorm: Float,
    val yNorm: Float,
    val scale: Float = 1.0f,
    val isPrimary: Boolean = false
)

object DashLayoutStore {
    val widgets = MutableStateFlow<List<DashWidgetConfig>>(defaultWidgets())
    val uiScale = MutableStateFlow(1.0f)
    val accentColorHex = MutableStateFlow(0xFF38BDF8L)
    val borderColorHex = MutableStateFlow(0xFF283044L)
    val openKnockLogTrigger = MutableStateFlow(false)
    val keepScreenOn = MutableStateFlow(true)
    val hiddenTabs = MutableStateFlow<Set<String>>(emptySet())
    val voiceStyleIndex = MutableStateFlow(0)
    val warnCoolantC = MutableStateFlow(100)
    val warnOilC = MutableStateFlow(115)
    val warnKnockDeg = MutableStateFlow(3)

    private fun defaultWidgets(): List<DashWidgetConfig> = listOf(
        DashWidgetConfig("main_tacho", DashGaugeType.TACHO, DashWidgetStyle.DIAL, xNorm = 0.01f, yNorm = 0.04f, scale = 1.0f, isPrimary = true),
        DashWidgetConfig("std_water", DashGaugeType.COOLANT, DashWidgetStyle.TILE, xNorm = 0.39f, yNorm = 0.05f, scale = 1.0f, isPrimary = false),
        DashWidgetConfig("std_oil", DashGaugeType.OIL_TEMP, DashWidgetStyle.TILE, xNorm = 0.39f, yNorm = 0.235f, scale = 1.0f, isPrimary = false),
        DashWidgetConfig("std_egt", DashGaugeType.EGT, DashWidgetStyle.TILE, xNorm = 0.39f, yNorm = 0.42f, scale = 1.0f, isPrimary = false),
        DashWidgetConfig("std_atf", DashGaugeType.ATF_TEMP, DashWidgetStyle.TILE, xNorm = 0.39f, yNorm = 0.605f, scale = 1.0f, isPrimary = false),
        DashWidgetConfig("std_volt", DashGaugeType.BATTERY, DashWidgetStyle.TILE, xNorm = 0.39f, yNorm = 0.79f, scale = 1.0f, isPrimary = false),
        DashWidgetConfig("main_speed", DashGaugeType.SPEED, DashWidgetStyle.DIAL, xNorm = 0.645f, yNorm = 0.04f, scale = 1.0f, isPrimary = true)
    )

    fun load(ctx: Context) {
        val prefs = ctx.getSharedPreferences("nismo_dash_layout_v6", Context.MODE_PRIVATE)
        uiScale.value = prefs.getFloat("ui_scale", 1.0f).coerceIn(0.80f, 1.35f)
        accentColorHex.value = prefs.getLong("accent_color", 0xFF38BDF8L)
        borderColorHex.value = prefs.getLong("border_color", 0xFF283044L)
        keepScreenOn.value = prefs.getBoolean("keep_screen_on", true)
        hiddenTabs.value = prefs.getStringSet("hidden_tabs", emptySet()) ?: emptySet()
        voiceStyleIndex.value = prefs.getInt("voice_style", 0).coerceIn(0, 2)
        warnCoolantC.value = prefs.getInt("warn_coolant", 100)
        warnOilC.value = prefs.getInt("warn_oil", 115)
        warnKnockDeg.value = prefs.getInt("warn_knock", 3)

        val raw = prefs.getString("widgets", null)
        if (raw == null) {
            widgets.value = defaultWidgets()
            return
        }
        if (raw.isBlank()) {
            widgets.value = emptyList()
            return
        }
        val parsed = raw.split(";").mapNotNull { token ->
            val parts = token.split("|")
            if (parts.size < 6) return@mapNotNull null
            val type = runCatching { DashGaugeType.valueOf(parts[1]) }.getOrNull() ?: return@mapNotNull null
            val style = runCatching { DashWidgetStyle.valueOf(parts[2]) }.getOrNull() ?: DashWidgetStyle.DIAL
            val x = (parts[3].toFloatOrNull() ?: 0.36f).coerceIn(0f, 0.88f)
            val y = (parts[4].toFloatOrNull() ?: 0.25f).coerceIn(0f, 0.88f)
            val sc = (parts[5].toFloatOrNull() ?: 1.0f).coerceIn(0.55f, 1.65f)
            val prim = parts.getOrNull(6)?.toBooleanStrictOrNull() ?: false
            DashWidgetConfig(parts[0], type, style, x, y, sc, prim)
        }
        widgets.value = parsed
    }

    fun changeUiScale(ctx: Context, delta: Float) {
        val next = (uiScale.value + delta).coerceIn(0.80f, 1.35f)
        uiScale.value = next
        ctx.getSharedPreferences("nismo_dash_layout_v6", Context.MODE_PRIVATE).edit()
            .putFloat("ui_scale", next).apply()
    }

    fun setAccentColor(ctx: Context, colorHex: Long) {
        accentColorHex.value = colorHex
        ctx.getSharedPreferences("nismo_dash_layout_v6", Context.MODE_PRIVATE).edit()
            .putLong("accent_color", colorHex).apply()
    }

    fun setBorderColor(ctx: Context, colorHex: Long) {
        borderColorHex.value = colorHex
        ctx.getSharedPreferences("nismo_dash_layout_v6", Context.MODE_PRIVATE).edit()
            .putLong("border_color", colorHex).apply()
    }

    fun setKeepScreenOn(ctx: Context, enabled: Boolean) {
        keepScreenOn.value = enabled
        ctx.getSharedPreferences("nismo_dash_layout_v6", Context.MODE_PRIVATE).edit()
            .putBoolean("keep_screen_on", enabled).apply()
    }
    fun toggleTabVisibility(ctx: Context, tabName: String) {
        val next = hiddenTabs.value.toMutableSet()
        if (next.contains(tabName)) next.remove(tabName) else next.add(tabName)
        hiddenTabs.value = next
        ctx.getSharedPreferences("nismo_dash_layout_v6", Context.MODE_PRIVATE).edit()
            .putStringSet("hidden_tabs", next).apply()
    }
    fun setVoiceStyle(ctx: Context, index: Int) {
        val clamped = index.coerceIn(0, 2)
        voiceStyleIndex.value = clamped
        ctx.getSharedPreferences("nismo_dash_layout_v6", Context.MODE_PRIVATE).edit()
            .putInt("voice_style", clamped).apply()
    }
    fun setWarnThresholds(ctx: Context, coolant: Int, oil: Int, knockDeg: Int) {
        warnCoolantC.value = coolant.coerceIn(85, 115)
        warnOilC.value = oil.coerceIn(95, 135)
        warnKnockDeg.value = knockDeg.coerceIn(1, 10)
        ctx.getSharedPreferences("nismo_dash_layout_v6", Context.MODE_PRIVATE).edit()
            .putInt("warn_coolant", warnCoolantC.value)
            .putInt("warn_oil", warnOilC.value)
            .putInt("warn_knock", warnKnockDeg.value)
            .apply()
    }
    fun resetThemeToDefault(ctx: Context) {
        setAccentColor(ctx, 0xFF38BDF8L)
        setBorderColor(ctx, 0xFF283044L)
        changeUiScale(ctx, 1.0f - uiScale.value)
        setKeepScreenOn(ctx, true)
    }
    fun addWidget(ctx: Context, type: DashGaugeType, style: DashWidgetStyle) {
        val idx = widgets.value.size
        val item = DashWidgetConfig(
            id = UUID.randomUUID().toString().take(8),
            type = type,
            style = style,
            xNorm = (0.37f + (idx % 3) * 0.03f).coerceIn(0.02f, 0.82f),
            yNorm = (0.14f + (idx % 4) * 0.14f).coerceIn(0.02f, 0.80f),
            scale = 1.0f,
            isPrimary = false
        )
        save(ctx, widgets.value + item)
    }
    fun updateWidget(ctx: Context, updated: DashWidgetConfig) {
        save(ctx, widgets.value.map { if (it.id == updated.id) updated else it })
    }
    fun removeWidget(ctx: Context, id: String) {
        save(ctx, widgets.value.filterNot { it.id == id })
    }
    fun resetToDefault(ctx: Context) = save(ctx, defaultWidgets())
    fun clearAll(ctx: Context) = save(ctx, emptyList())
    private fun save(ctx: Context, list: List<DashWidgetConfig>) {
        widgets.value = list
        val serialized = list.joinToString(";") {
            "${it.id}|${it.type.name}|${it.style.name}|${it.xNorm}|${it.yNorm}|${it.scale}|${it.isPrimary}"
        }
        ctx.getSharedPreferences("nismo_dash_layout_v6", Context.MODE_PRIVATE).edit()
            .putString("widgets", serialized).apply()
    }
}
@Composable
fun rememberAppAccentColor(): Color {
    val hex by DashLayoutStore.accentColorHex.collectAsState()
    return Color(hex)
}
@Composable
fun rememberAppBorderColor(): Color {
    val hex by DashLayoutStore.borderColorHex.collectAsState()
    return Color(hex)
}object SensorSelectionStore {
    val enabledParams = MutableStateFlow(ConsultParam.entries.toSet())

    fun load(ctx: Context) {
        val prefs = ctx.getSharedPreferences("nismo_sensor_selection", Context.MODE_PRIVATE)
        val saved = prefs.getStringSet("enabled_params", null)
        if (saved != null && saved.isNotEmpty()) {
            val parsed = ConsultParam.entries.filter { saved.contains(it.name) }.toSet()
            if (parsed.isNotEmpty()) enabledParams.value = parsed
        }
    }

    fun toggle(ctx: Context, param: ConsultParam) {
        val cur = enabledParams.value.toMutableSet()
        if (cur.contains(param)) {
            if (cur.size <= 1) return
            cur.remove(param)
        } else {
            cur.add(param)
        }
        save(ctx, cur)
    }

    fun selectAll(ctx: Context) = save(ctx, ConsultParam.entries.toSet())
    fun selectTrackPreset(ctx: Context) = save(ctx, setOf(ConsultParam.RPM, ConsultParam.COOLANT, ConsultParam.TPS, ConsultParam.TIMING))

    private fun save(ctx: Context, set: Set<ConsultParam>) {
        enabledParams.value = set
        ctx.getSharedPreferences("nismo_sensor_selection", Context.MODE_PRIVATE).edit()
            .putStringSet("enabled_params", set.map { it.name }.toSet())
            .apply()
    }

    // Опрос ЭБУ идёт по фиксированному позиционному списку FIXED_REGS — динамический выбор регистров убран.
    // enabledParams остаётся только как настройка колонок CSV-лога в LogsScreen.

    fun estimatedHz(): Int {
        val regCount = ConsultManager.FIXED_REGS.size
        return (1000f / (regCount * 5.2f + 35f)).toInt().coerceIn(4, 25)
    }
}

data class CarProfile(
    val configured: Boolean = false,
    val chassis: String = "R33",
    val year: Int = 1995,
    val engine: String = "RB25DET",
    val gearbox: String = "МКПП (5/6-ст)",
    val hasOilCooler: Boolean = false,
    val hasHicas: Boolean = true,
    val hasAbs: Boolean = true,
    val hasAttesa: Boolean = false,
    val autoLogOnConnect: Boolean = false,
    val voiceAlertsEnabled: Boolean = true,
) {
    val isManual: Boolean get() = gearbox.startsWith("МКПП")
    val isNeo: Boolean get() = engine.contains("NEO")
    val shortTitle: String get() = "$chassis • $engine"
    val redlineRpm: Float get() = when (engine) {
        "RB26DETT" -> 8000f
        "RB20DET", "RB25DET NEO" -> 7500f
        else -> 7000f
    }
}

object CarProfileStore {
    val profile = MutableStateFlow(CarProfile())

    fun load(ctx: Context) {
        val prefs = ctx.getSharedPreferences("nismo_car_profile", Context.MODE_PRIVATE)
        val loaded = CarProfile(
            configured = prefs.getBoolean("configured", false),
            chassis = prefs.getString("chassis", "R33") ?: "R33",
            year = prefs.getInt("year", 1995),
            engine = prefs.getString("engine", "RB25DET") ?: "RB25DET",
            gearbox = prefs.getString("gearbox", "МКПП (5/6-ст)") ?: "МКПП (5/6-ст)",
            hasOilCooler = prefs.getBoolean("hasOilCooler", false),
            hasHicas = prefs.getBoolean("hasHicas", true),
            hasAbs = prefs.getBoolean("hasAbs", true),
            hasAttesa = prefs.getBoolean("hasAttesa", false),
            autoLogOnConnect = prefs.getBoolean("autoLogOnConnect", false),
            voiceAlertsEnabled = prefs.getBoolean("voiceAlertsEnabled", true),
        )
        profile.value = loaded
        applyEngineDefaults(loaded)
    }

    fun save(ctx: Context, newProfile: CarProfile) {
        val finalProfile = newProfile.copy(configured = true)
        ctx.getSharedPreferences("nismo_car_profile", Context.MODE_PRIVATE).edit()
            .putBoolean("configured", true)
            .putString("chassis", finalProfile.chassis)
            .putInt("year", finalProfile.year)
            .putString("engine", finalProfile.engine)
            .putString("gearbox", finalProfile.gearbox)
            .putBoolean("hasOilCooler", finalProfile.hasOilCooler)
            .putBoolean("hasHicas", finalProfile.hasHicas)
            .putBoolean("hasAbs", finalProfile.hasAbs)
            .putBoolean("hasAttesa", finalProfile.hasAttesa)
            .putBoolean("autoLogOnConnect", finalProfile.autoLogOnConnect)
            .putBoolean("voiceAlertsEnabled", finalProfile.voiceAlertsEnabled)
            .apply()
        profile.value = finalProfile
        applyEngineDefaults(finalProfile)
    }

    fun setOilCooler(ctx: Context, enabled: Boolean) = save(ctx, profile.value.copy(hasOilCooler = enabled))
    fun setHasHicas(ctx: Context, enabled: Boolean) = save(ctx, profile.value.copy(hasHicas = enabled))
    fun setHasAbs(ctx: Context, enabled: Boolean) = save(ctx, profile.value.copy(hasAbs = enabled))
    fun setHasAttesa(ctx: Context, enabled: Boolean) = save(ctx, profile.value.copy(hasAttesa = enabled))
    fun setAutoLogOnConnect(ctx: Context, enabled: Boolean) = save(ctx, profile.value.copy(autoLogOnConnect = enabled))
    fun setVoiceAlerts(ctx: Context, enabled: Boolean) = save(ctx, profile.value.copy(voiceAlertsEnabled = enabled))
    fun resetSetup() { profile.value = profile.value.copy(configured = false) }

    private fun applyEngineDefaults(p: CarProfile) {
        if (p.engine == "RB26DETT") {
            ConsultManager.selectedMaf.value = MafType.RB26_TWIN
        } else if (ConsultManager.selectedMaf.value == MafType.RB26_TWIN) {
            ConsultManager.selectedMaf.value = MafType.STOCK_RB
        }
    }
}

data class ActiveTestState(
    val disabledCylindersMask: Int = 0,
    val aacOverridePct: Int? = null,
    val fuelPumpForced: Boolean = false,
    val fanForced: Boolean = false,
    val timingLocked: Boolean = false,
    val timingTrimDeg: Int = 0,
    val idleRpmTrim: Int = 0,
    val hicasDirection: Int = 0,
    val hicasStatus: String = "Рейка HICAS (0xE4): центр",
    val romDumpInProgress: Boolean = false,
    val romDumpProgressPct: Int = 0,
    val romDumpStatus: String = "Готов к выгрузке прошивки ЭБУ (0xC9)",
    val statusNote: String = "Штатный режим работы ЭБУ"
)

data class KnockEvent(
    val timestampMs: Long,
    val timeLabel: String,
    val rpm: Int,
    val mafGs: Float,
    val mafVolts: Float,
    val loadTpMs: Float,
    val retardDeg: Int
)

data class KnockTracePoint(
    val retardDeg: Float,
    val loadTpMs: Float
)

object KnockTracker {
    val events = MutableStateFlow<List<KnockEvent>>(emptyList())
    val trace = MutableStateFlow<List<KnockTracePoint>>(emptyList())
    val maxRetardDeg = MutableStateFlow(0)
    private var lastEventMs = 0L

    fun recordTick(d: RbTelemetry) {
        if (!d.connected && !d.demoMode) return
        val retard = if (d.knockActive) d.knockRetardDeg else 0
        val pt = KnockTracePoint(retardDeg = retard.toFloat(), loadTpMs = d.loadTpMs)
        trace.value = (trace.value + pt).takeLast(90)

        if (retard > 0) {
            if (retard > maxRetardDeg.value) maxRetardDeg.value = retard
            val now = System.currentTimeMillis()
            if (now - lastEventMs > 1200L) {
                lastEventMs = now
                val stamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(now))
                val ev = KnockEvent(
                    timestampMs = now,
                    timeLabel = stamp,
                    rpm = d.rpm,
                    mafGs = d.mafGs,
                    mafVolts = d.maf1Volts,
                    loadTpMs = d.loadTpMs,
                    retardDeg = retard
                )
                events.value = (listOf(ev) + events.value).take(100)
            }
        }
    }

    fun clear() {
        events.value = emptyList()
        trace.value = emptyList()
        maxRetardDeg.value = 0
        lastEventMs = 0L
    }
}

data class ScopeSample(
    val o2Volts: Float,
    val timingDeg: Float,
    val mafVolts: Float,
    val rpm: Int
)

data class DynoPoint(
    val rpm: Int,
    val hp: Float,
    val torqueNm: Float
)

data class ClimateTelemetry(
    val probed: Boolean = false,
    val supportedByConsult: Boolean = false,
    val statusMessage: String = "Нажмите «Проверить блок климата (0xDC)»",
    val cabinTempC: Int? = null,
    val ambientTempC: Int? = null,
    val evapTempC: Int? = null,
    val sunLoadPct: Int? = null,
    val mixDoorPct: Int? = null,
    val blowerSpeedStep: Int? = null,
    val climateDtcs: List<ConsultDtc> = emptyList()
)

data class RbTelemetry(
    val connected: Boolean = false,
    val demoMode: Boolean = false,
    val statusText: String = "Адаптер USB Consult не подключен",
    val ecuId: String = "—",
    val tcuId: String = "—",
    val tcuStatus: String = "МКПП",
    val rpm: Int = 0,
    val speedKmh: Int = 0,
    val coolantC: Int = 0,
    val oilTempEstC: Int = 0,
    val egtEstC: Int = 0,
    val ambientTempC: Int? = null,
    val gpsSatellitesCount: Int = 0,
    val gpsHasFix: Boolean = false,
    val batteryV: Float = 0f,
    val maf1Volts: Float = 0f,
    val maf2Volts: Float? = null,
    val mafGs: Float = 0f,
    val tpsVolts: Float = 0f,
    val tpsPct: Float = 0f,
    val injPwMs: Float = 0f,
    val injDutyPct: Float = 0f,
    val loadTpMs: Float = 0f,
    val boostBar: Float? = null,
    val timingDeg: Float = 0f,
    val knockActive: Boolean = false,
    val knockRetardDeg: Int = 0,
    val maxKnockRetardDeg: Int = 0,
    val knockEventsCount: Int = 0,
    val estHp: Int = 0,
    val estTorqueNm: Int = 0,
    val peakHp: Int = 0,
    val peakTorqueNm: Int = 0,
    val tripDistKm: Float = 0f,
    val tripFuelL: Float = 0f,
    val tripAvgL100: Float = 0f,
    val tripAvgSpeedKmh: Int = 0,
    val tripTimeSec: Int = 0,
    val peakRpm: Int = 0,
    val peakCoolantC: Int = 0,
    val peakOilC: Int = 0,
    val peakEgtC: Int = 0,
    val peakMafVolts: Float = 0f,
    val peakBoostBar: Float? = null,
    val aacPct: Float = 0f,
    val o2Volts: Float = 0f,
    val o2FaultWarn: Boolean = false,
    val o2FaultReason: String = "",
    val afTrimPct: Float = 0f,
    val boostSolPct: Float = 0f,
    val instLh: Float = 0f,
    val instL100: Float? = null,
    val flagIdleSwitch: Boolean = false,
    val flagStartSignal: Boolean = false,
    val flagParkNeutral: Boolean = false,
    val flagPowerSteering: Boolean = false,
    val flagAcSwitch: Boolean = false,
    val flagFuelPump: Boolean = false,
    val flagCoolingFan: Boolean = false,
    val flagAcRelay: Boolean = false,
    val flagVctSolenoid: Boolean = false,
    val flagClosedLoop: Boolean = false,
    val isAutomatic: Boolean = false,
    val gear: Int? = null,
    val range: String = "—",
    val atfC: Int? = null,
    val turbineRpm: Int? = null,
    val lockUpPct: Float = 0f,
    val linePressurePct: Float = 0f,
    val tcuTpsVolts: Float = 0f,
    val tcuBatteryV: Float = 0f,
    val last0to100Sec: Float? = null,
    val best0to100Sec: Float? = null,
    val last402mSec: Float? = null,
    val trapSpeed402: Int? = null,
)
data class ConsultDtc(
    val code: String,
    val titleRu: String,
    val descEn: String,
    val startsAgo: Int,
)
data class DtcGuide(
    val summary: String,
    val suspectParts: List<String>,
    val repairSteps: List<String>
)


