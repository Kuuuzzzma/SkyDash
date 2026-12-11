package com.mynissan.skyline

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynissan.skyline.screens.tests.TestOutlineBtn
import com.mynissan.skyline.screens.tests.TestsActiveEcuTab
import com.mynissan.skyline.screens.tests.TestsBatteryTab
import kotlinx.coroutines.delay

@Composable
fun ActiveTestsScreen(d: RbTelemetry) {
    val profile by CarProfileStore.profile.collectAsState()
    val accentColor = rememberAppAccentColor()
    val panelBorderColor = rememberAppBorderColor()
    val online = d.connected || d.demoMode
    val isRealEcu = d.connected && !d.demoMode

    // 0 = Активные тесты ЭБУ (Цилиндры, Реле/Насос, ХХ/УОЗ, HICAS по профилю), 1 = АКБ и зарядка
    var subTab by remember { mutableIntStateOf(0) }
    var disabledMask by remember { mutableIntStateOf(0) }
    var fuelPumpForced by remember { mutableStateOf(false) }
    var fanForced by remember { mutableStateOf(false) }
    var timingLocked by remember { mutableStateOf(false) }
    var timingTrim by remember { mutableIntStateOf(0) }
    var aacOverride by remember { mutableStateOf(null as Int?) }
    var hicasDir by remember { mutableIntStateOf(0) }
    var testStatus by remember { mutableStateOf("Выберите исполнительный механизм или тест (защита активна)") }

    // Мониторинг АКБ: напряжение в бортовой сети, напряжение в покое, просадка при запуске и зарядка
    var battHistory by remember { mutableStateOf(emptyList<Float>()) }
    var minBattVolts by remember { mutableFloatStateOf(99f) }
    var maxBattVolts by remember { mutableFloatStateOf(0f) }
    var restPreStartVolts by remember { mutableFloatStateOf(0f) }
    var crankDropMinVolts by remember { mutableFloatStateOf(0f) }

    // 1. Защита безопасности при начале движения, нажатии на газ или запуске двигателя
    LaunchedEffect(d.speedKmh, d.tpsPct, d.rpm, isRealEcu) {
        if (!isRealEcu) return@LaunchedEffect
        if (d.speedKmh > 0) {
            if (disabledMask != 0 || timingLocked || timingTrim != 0 || aacOverride != null || hicasDir != 0) {
                disabledMask = 0
                timingLocked = false
                timingTrim = 0
                aacOverride = null
                hicasDir = 0
                testStatus = "БЕЗОПАСНОСТЬ: тесты сброшены при движении (${d.speedKmh} км/ч)"
            }
        }
        if ((d.tpsPct > 8f || d.rpm > 1800) && (timingLocked || aacOverride != null)) {
            timingLocked = false
            aacOverride = null
            testStatus = "БЕЗОПАСНОСТЬ: фиксация УОЗ / AAC снята при нажатии на газ"
        }
        if (d.rpm > 450 && fuelPumpForced) {
            fuelPumpForced = false
        }
    }

    // 2. Автовозврат отключённых цилиндров через 15 секунд (защита свечей и катализатора)
    LaunchedEffect(disabledMask) {
        if (disabledMask != 0) {
            delay(15_000L)
            disabledMask = 0
            testStatus = "БЕЗОПАСНОСТЬ: все цилиндры включены по таймеру (15 сек)"
        }
    }

    // 3. Автоотключение принудительного бензонасоса через 10 секунд
    LaunchedEffect(fuelPumpForced) {
        if (fuelPumpForced) {
            delay(10_000L)
            fuelPumpForced = false
            testStatus = "БЕЗОПАСНОСТЬ: тест бензонасоса завершён по таймеру (10 сек)"
        }
    }

    // Запись данных для вкладки "АКБ и зарядка"
    LaunchedEffect(d.batteryV, d.rpm, d.flagStartSignal, online) {
        if (!online || d.batteryV <= 1f) return@LaunchedEffect
        val v = d.batteryV
        battHistory = (battHistory + v).takeLast(90)
        if (v < minBattVolts) minBattVolts = v
        if (v > maxBattVolts) maxBattVolts = v

        if (d.rpm < 150 && !d.flagStartSignal) {
            restPreStartVolts = v
        }
        if (d.flagStartSignal || (d.rpm in 150..520 && v < 11.8f)) {
            if (crankDropMinVolts == 0f || v < crankDropMinVolts) {
                crankDropMinVolts = v
            }
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Верхняя панель из 2 вкладок: Активные тесты ЭБУ и АКБ и зарядка
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, panelBorderColor, RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TestOutlineBtn("АКТИВНЫЕ ТЕСТЫ ЭБУ", subTab == 0, accentColor, Modifier.weight(1f)) { subTab = 0 }
            TestOutlineBtn("АКБ И ЗАРЯДКА", subTab == 1, accentColor, Modifier.weight(1f)) { subTab = 1 }
        }

        when (subTab) {
            0 -> TestsActiveEcuTab(
                d = d,
                profile = profile,
                accentColor = accentColor,
                panelBorderColor = panelBorderColor,
                online = online,
                isRealEcu = isRealEcu,
                testStatus = testStatus,
                onTestStatusChange = { testStatus = it },
                disabledMask = disabledMask,
                onDisabledMaskChange = { disabledMask = it },
                fuelPumpForced = fuelPumpForced,
                onFuelPumpForcedChange = { fuelPumpForced = it },
                fanForced = fanForced,
                onFanForcedChange = { fanForced = it },
                timingLocked = timingLocked,
                onTimingLockedChange = { timingLocked = it },
                timingTrim = timingTrim,
                onTimingTrimChange = { timingTrim = it },
                aacOverride = aacOverride,
                onAacOverrideChange = { aacOverride = it },
                hicasDir = hicasDir,
                onHicasDirChange = { hicasDir = it }
            )
            1 -> TestsBatteryTab(
                d = d,
                accentColor = accentColor,
                panelBorderColor = panelBorderColor,
                online = online,
                battHistory = battHistory,
                minBattVolts = minBattVolts,
                maxBattVolts = maxBattVolts,
                restPreStartVolts = restPreStartVolts,
                crankDropMinVolts = crankDropMinVolts,
                onBattHistoryChange = { battHistory = it },
                onRestPreStartVoltsChange = { restPreStartVolts = it },
                onCrankDropMinVoltsChange = { crankDropMinVolts = it }
            )
        }
    }
}
