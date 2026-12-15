package com.mynissan.skyline.screens.tests

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynissan.skyline.CarProfile
import com.mynissan.skyline.ConsultManager
import com.mynissan.skyline.RbTelemetry

@Composable
internal fun TestsActiveEcuTab(
    d: RbTelemetry,
    profile: CarProfile,
    accentColor: Color,
    panelBorderColor: Color,
    online: Boolean,
    isRealEcu: Boolean,
    testStatus: String,
    onTestStatusChange: (String) -> Unit,
    disabledMask: Int,
    onDisabledMaskChange: (Int) -> Unit,
    fuelPumpForced: Boolean,
    onFuelPumpForcedChange: (Boolean) -> Unit,
    fanForced: Boolean,
    onFanForcedChange: (Boolean) -> Unit,
    timingLocked: Boolean,
    onTimingLockedChange: (Boolean) -> Unit,
    timingTrim: Int,
    onTimingTrimChange: (Int) -> Unit,
    aacOverride: Int?,
    onAacOverrideChange: (Int?) -> Unit,
    hicasDir: Int,
    onHicasDirChange: (Int) -> Unit
) {
    // Вкладка 1: Объединённые тесты (Цилиндры + Реле/Насос + ХХ/УОЗ + HICAS по профилю авто)
    Column(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF161B26))
            .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                testStatus,
                color = accentColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (online) "Обороты: ${d.rpm} об/мин • Скорость: ${d.speedKmh} км/ч" else "Нет связи с ЭБУ",
                color = Color(0xFF94A3B8),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }

        // Активные тесты разрешены только на стоящем автомобиле (0 км/ч).
        val movementBlocked = d.speedKmh > 0f
        LaunchedEffect(movementBlocked) {
            if (movementBlocked) {
                if (disabledMask != 0) {
                    onDisabledMaskChange(0)
                    if (isRealEcu) ConsultManager.resetAllActiveTests()
                }
                if (fuelPumpForced) {
                    onFuelPumpForcedChange(false)
                    if (isRealEcu) ConsultManager.toggleFuelPumpTest()
                }
                if (fanForced) {
                    onFanForcedChange(false)
                    if (isRealEcu) ConsultManager.toggleCoolingFanTest()
                }
                if (aacOverride != null) {
                    onAacOverrideChange(null)
                    if (isRealEcu) ConsultManager.setAacOverride(null)
                }
                if (timingLocked) {
                    onTimingLockedChange(false)
                    if (isRealEcu) ConsultManager.toggleTimingLock()
                }
                if (timingTrim != 0) {
                    onTimingTrimChange(0)
                    if (isRealEcu) ConsultManager.adjustBaseTiming(0)
                }
                if (hicasDir != 0) {
                    onHicasDirChange(0)
                    if (isRealEcu) ConsultManager.steerHicas(0)
                }
                onTestStatusChange("Активные тесты отключены: автомобиль движется")
            }
        }
        if (movementBlocked) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF450A0A))
                    .border(1.dp, Color(0xFFEF4444), RoundedCornerShape(8.dp))
                    .padding(horizontal = 9.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "ТЕСТЫ ЗАБЛОКИРОВАНЫ: СКОРОСТЬ ${d.speedKmh} КМ/Ч — ОСТАНОВИТЕ АВТОМОБИЛЬ",
                    color = Color(0xFFFCA5A5),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        CompositionLocalProvider(LocalTestButtonsEnabled provides !movementBlocked) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
            // 1. Баланс цилиндров (отключение форсунок 1–6 с проверками безопасности)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color(0xFF161B26))
                    .border(1.dp, panelBorderColor, RoundedCornerShape(9.dp))
                    .padding(9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "БАЛАНС ЦИЛИНДРОВ (МАКС. 2 ОДНОВРЕМЕННО • АВТОВОЗВРАТ 15 СЕК)",
                        color = Color(0xFF94A3B8),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.weight(1f)
                    )
                    if (disabledMask != 0) {
                        TestOutlineBtn("ВКЛЮЧИТЬ ВСЕ", false, accentColor) {
                            onDisabledMaskChange(0)
                            if (isRealEcu) ConsultManager.resetAllActiveTests()
                            onTestStatusChange("Все 6 цилиндров включены в штатную работу")
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (cyl in 1..6) {
                        val bit = 1 shl (cyl - 1)
                        val isOff = (disabledMask and bit) != 0
                        TestOutlineBtn(
                            text = if (isOff) "ЦИЛ. $cyl: ВЫКЛ" else "ЦИЛ. $cyl: ВКЛ",
                            active = isOff,
                            accent = accentColor,
                            danger = isOff,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (!online) {
                                onTestStatusChange("Подключите ЭБУ или включите ДЕМО-режим")
                                return@TestOutlineBtn
                            }
                            if (isRealEcu && d.speedKmh > 0) {
                                onTestStatusChange("ЗАПРЕЩЕНО В ДВИЖЕНИИ: остановите автомобиль")
                                return@TestOutlineBtn
                            }
                            if (isRealEcu && d.rpm !in 500..1500) {
                                onTestStatusChange("Доступно только на холостом ходу (500–1500 об/мин)")
                                return@TestOutlineBtn
                            }
                            val nextMask = disabledMask xor bit
                            if (Integer.bitCount(nextMask) > 2) {
                                onTestStatusChange("БЕЗОПАСНОСТЬ: нельзя отключать более 2 цилиндров одновременно")
                                return@TestOutlineBtn
                            }
                            onDisabledMaskChange(nextMask)
                            if (isRealEcu) ConsultManager.toggleCylinderCut(cyl - 1)
                            onTestStatusChange(
                                if ((nextMask and bit) != 0) {
                                    "Форсунка цилиндра №$cyl отключена (автовозврат через 15 сек)"
                                } else {
                                    "Цилиндр №$cyl включён в работу"
                                }
                            )
                        }
                    }
                }
            }

            // 2. Исполнительные механизмы и базовый УОЗ (левая/правая колонка)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color(0xFF161B26))
                    .border(1.dp, panelBorderColor, RoundedCornerShape(9.dp))
                    .padding(9.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "ИСПОЛНИТЕЛЬНЫЕ МЕХАНИЗМЫ И БАЗОВЫЙ УОЗ",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TestControlBlock("ТОПЛИВНЫЙ НАСОС • 10 СЕК", Modifier.fillMaxWidth()) {
                            TestOutlineBtn(
                                text = "ТОПЛИВНЫЙ НАСОС",
                                active = fuelPumpForced,
                                accent = accentColor,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (!online) {
                                    onTestStatusChange("Подключите ЭБУ или включите ДЕМО-режим")
                                    return@TestOutlineBtn
                                }
                                if (isRealEcu && (d.speedKmh > 0 || d.rpm > 0)) {
                                    onTestStatusChange("БЕЗОПАСНОСТЬ: заглушите двигатель (тест только при зажигании)")
                                    return@TestOutlineBtn
                                }
                                val newValue = !fuelPumpForced
                                onFuelPumpForcedChange(newValue)
                                if (isRealEcu) ConsultManager.toggleFuelPumpTest()
                                onTestStatusChange(if (newValue) "Бензонасос запущен на 10 секунд для проверки давления" else "Управление насосом передано ЭБУ")
                            }
                        }
                        TestControlBlock("ВЕНТИЛЯТОР ОХЛАЖДЕНИЯ", Modifier.fillMaxWidth()) {
                            TestOutlineBtn(
                                text = "ВЕНТИЛЯТОР ОХЛАЖДЕНИЯ",
                                active = fanForced,
                                accent = accentColor,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (!online) {
                                    onTestStatusChange("Подключите ЭБУ или включите ДЕМО-режим")
                                    return@TestOutlineBtn
                                }
                                val newValue = !fanForced
                                onFanForcedChange(newValue)
                                if (isRealEcu) ConsultManager.toggleCoolingFanTest()
                                onTestStatusChange(if (newValue) "Электровентилятор радиатора принудительно включён" else "Вентилятор переведён в авторежим")
                            }
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TestControlBlock(
                            "КЛАПАН ХХ (AAC: ${if (online) "${d.aacPct.toInt()}%" else "—"})",
                            Modifier.fillMaxWidth()
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TestOutlineBtn("АВТО", aacOverride == null, accentColor, Modifier.weight(1.1f)) {
                                    onAacOverrideChange(null)
                                    if (isRealEcu) ConsultManager.setAacOverride(null)
                                    onTestStatusChange("Клапан ХХ (AAC) переведён в штатный режим ЭБУ")
                                }
                                listOf(25, 50, 75).forEach { pct ->
                                    TestOutlineBtn("$pct%", aacOverride == pct, accentColor, Modifier.weight(1f)) {
                                        if (!online) {
                                            onTestStatusChange("Подключите ЭБУ или включите ДЕМО-режим")
                                            return@TestOutlineBtn
                                        }
                                        if (isRealEcu && (d.speedKmh > 0 || d.tpsPct > 5f)) {
                                            onTestStatusChange("БЕЗОПАСНОСТЬ: доступно только на месте при отпущенном газе")
                                            return@TestOutlineBtn
                                        }
                                        onAacOverrideChange(pct)
                                        if (isRealEcu) ConsultManager.setAacOverride(pct)
                                        onTestStatusChange("Задано открытие клапана ХХ (AAC): $pct%")
                                    }
                                }
                            }
                        }
                        TestControlBlock(
                            "УГОЛ ЗАЖИГАНИЯ (УОЗ: ${if (online) "%.1f°".format(d.timingDeg) else "—"})",
                            Modifier.fillMaxWidth()
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TestOutlineBtn("-2°", false, accentColor, Modifier.weight(0.8f)) {
                                    if (isRealEcu && d.speedKmh > 0) {
                                        onTestStatusChange("ЗАПРЕЩЕНО В ДВИЖЕНИИ: остановите автомобиль")
                                        return@TestOutlineBtn
                                    }
                                    val nextTrim = (timingTrim - 2).coerceIn(-6, 6)
                                    onTimingTrimChange(nextTrim)
                                    if (isRealEcu) ConsultManager.adjustBaseTiming(nextTrim)
                                    onTestStatusChange("Коррекция УОЗ: " + (if (nextTrim >= 0) "+${nextTrim}°" else "${nextTrim}°"))
                                }
                                TestOutlineBtn("0°", timingTrim == 0 && !timingLocked, accentColor, Modifier.weight(0.8f)) {
                                    onTimingTrimChange(0)
                                    onTimingLockedChange(false)
                                    if (isRealEcu) {
                                        ConsultManager.adjustBaseTiming(0)
                                        ConsultManager.toggleTimingLock()
                                    }
                                    onTestStatusChange("УОЗ возвращён в штатную карту")
                                }
                                TestOutlineBtn("+2°", false, accentColor, Modifier.weight(0.8f)) {
                                    if (isRealEcu && d.speedKmh > 0) {
                                        onTestStatusChange("ЗАПРЕЩЕНО В ДВИЖЕНИИ: остановите автомобиль")
                                        return@TestOutlineBtn
                                    }
                                    val nextTrim = (timingTrim + 2).coerceIn(-6, 6)
                                    onTimingTrimChange(nextTrim)
                                    if (isRealEcu) ConsultManager.adjustBaseTiming(nextTrim)
                                    onTestStatusChange("Коррекция УОЗ: " + (if (nextTrim >= 0) "+${nextTrim}°" else "${nextTrim}°"))
                                }
                                TestOutlineBtn(if (timingLocked) "15° фиксация ВКЛ" else "Фикс 15°", timingLocked, accentColor, Modifier.weight(1.2f)) {
                                    if (!online) {
                                        onTestStatusChange("Подключите ЭБУ или включите ДЕМО-режим")
                                        return@TestOutlineBtn
                                    }
                                    if (isRealEcu && (d.speedKmh > 0 || d.tpsPct > 5f)) {
                                        onTestStatusChange("БЕЗОПАСНОСТЬ: фиксация 15° только на месте на ХХ")
                                        return@TestOutlineBtn
                                    }
                                    val nextLocked = !timingLocked
                                    onTimingLockedChange(nextLocked)
                                    if (isRealEcu) ConsultManager.toggleTimingLock()
                                    onTestStatusChange(if (nextLocked) "Базовый УОЗ зафиксирован на 15° для стробоскопа" else "Фиксация УОЗ снята")
                                }
                            }
                        }
                    }
                }
            }

            // 4. Задняя подруливающая рейка Super HICAS (только если выбрана в конфиге авто и авто стоит на месте)
            if (profile.hasHicas) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color(0xFF161B26))
                        .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(9.dp))
                        .padding(9.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("ТЕСТ ЗАДНЕЙ РЕЙКИ SUPER HICAS (БЛОК 0xE4 • ТОЛЬКО НА СТОЯНКЕ)", color = accentColor, fontSize = 10.sp, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TestOutlineBtn("◄ ПОВОРОТ ВЛЕВО", hicasDir == -1, accentColor, Modifier.weight(1f)) {
                            if (isRealEcu && d.speedKmh > 0) {
                                onTestStatusChange("ЗАПРЕЩЕНО В ДВИЖЕНИИ: тест HICAS только на стоящем авто!")
                                return@TestOutlineBtn
                            }
                            onHicasDirChange(-1)
                            if (isRealEcu) ConsultManager.steerHicas(-1)
                            onTestStatusChange("HICAS (0xE4): команда поворота задней рейки ВЛЕВО")
                        }
                        TestOutlineBtn("ЦЕНТР (НЕЙТРАЛЬ)", hicasDir == 0, accentColor, Modifier.weight(1f)) {
                            onHicasDirChange(0)
                            if (isRealEcu) ConsultManager.steerHicas(0)
                            onTestStatusChange("HICAS (0xE4): задняя рейка установлена в центр")
                        }
                        TestOutlineBtn("ПОВОРОТ ВПРАВО ►", hicasDir == 1, accentColor, Modifier.weight(1f)) {
                            if (isRealEcu && d.speedKmh > 0) {
                                onTestStatusChange("ЗАПРЕЩЕНО В ДВИЖЕНИИ: тест HICAS только на стоящем авто!")
                                return@TestOutlineBtn
                            }
                            onHicasDirChange(1)
                            if (isRealEcu) ConsultManager.steerHicas(1)
                            onTestStatusChange("HICAS (0xE4): команда поворота задней рейки ВПРАВО")
                        }
                    }
                }
            }
        }
    }
}
}







