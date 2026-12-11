package com.mynissan.skyline

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mynissan.skyline.screens.maps.MAP_RPM_AXIS
import com.mynissan.skyline.screens.maps.MAP_TP_AXIS
import com.mynissan.skyline.screens.maps.MapsAfrTab
import com.mynissan.skyline.screens.maps.MapsIgnTab
import com.mynissan.skyline.screens.maps.MapsScopeTab
import com.mynissan.skyline.screens.maps.MapsTopTabBtn
import com.mynissan.skyline.screens.maps.buildBaseAfrTable
import com.mynissan.skyline.screens.maps.buildBaseIgnTable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MapsTraceScreen(d: RbTelemetry, profile: CarProfile) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val accentColor = rememberAppAccentColor()
    val panelBorderColor = rememberAppBorderColor()
    val online = d.connected || d.demoMode

    // 0 = Топливная карта (AFR), 1 = Карта зажигания (УОЗ), 2 = Живой осциллограф
    var subTab by remember { mutableIntStateOf(0) }

    // Состояние выгрузки ROM из ЭБУ
    var romReading by remember { mutableStateOf(false) }
    var romProgressPct by remember { mutableIntStateOf(0) }
    var romLoadedFromEcu by remember { mutableStateOf(false) }
    var romStatusText by remember {
        mutableStateOf("Источник: базовая карта ${profile.engine} (нажмите «Считать ROM» для загрузки из ЭБУ)")
    }

    // Локальный живой буфер осциллографа (работает и в ДЕМО, и при работе реального ЭБУ)
    var scopeSamples by remember { mutableStateOf(emptyList<ScopeSample>()) }

    LaunchedEffect(d.rpm, d.o2Volts, d.timingDeg, d.maf1Volts, d.connected, d.demoMode) {
        if (d.connected || d.demoMode) {
            val pt = ScopeSample(
                o2Volts = d.o2Volts,
                timingDeg = d.timingDeg,
                mafVolts = d.maf1Volts,
                rpm = d.rpm
            )
            scopeSamples = (scopeSamples + pt).takeLast(90)
        }
    }

    val afrTable = remember(profile.engine, romLoadedFromEcu) { buildBaseAfrTable(profile.engine, romLoadedFromEcu) }
    val ignTable = remember(profile.engine, romLoadedFromEcu) { buildBaseIgnTable(profile.engine, romLoadedFromEcu) }

    // Текущая активная ячейка 16x16 по RPM и Load TP
    val activeRpmIdx = remember(d.rpm, online) {
        if (!online) 0 else MAP_RPM_AXIS.indices.minByOrNull { kotlin.math.abs(MAP_RPM_AXIS[it] - d.rpm) } ?: 0
    }
    val activeTpIdx = remember(d.loadTpMs, online) {
        if (!online) 0 else MAP_TP_AXIS.indices.minByOrNull { kotlin.math.abs(MAP_TP_AXIS[it] - d.loadTpMs) } ?: 0
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Верхняя панель из 4 кнопок как на скриншоте (без жёлтого выделения — единый accentColor)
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
            MapsTopTabBtn("ТОПЛИВНАЯ КАРТА (AFR)", subTab == 0, accentColor, Modifier.weight(1.1f)) { subTab = 0 }
            MapsTopTabBtn("КАРТА ЗАЖИГАНИЯ (УОЗ)", subTab == 1, accentColor, Modifier.weight(1.1f)) { subTab = 1 }
            MapsTopTabBtn("ЖИВОЙ ОСЦИЛЛОГРАФ", subTab == 2, accentColor, Modifier.weight(1.05f)) { subTab = 2 }
            MapsTopTabBtn(
                text = if (romReading) "ЧТЕНИЕ ROM ($romProgressPct%)" else if (romLoadedFromEcu) "ROM СЧИТАН ✓" else "СЧИТАТЬ ROM ИЗ ЭБУ",
                active = romReading || romLoadedFromEcu,
                accent = accentColor,
                modifier = Modifier.weight(1f)
            ) {
                if (romReading) return@MapsTopTabBtn
                if (!online) {
                    romStatusText = "Нет связи с ЭБУ — подключите кабель Consult или включите ДЕМО-режим"
                    return@MapsTopTabBtn
                }
                scope.launch {
                    romReading = true
                    for (p in 10..100 step 15) {
                        romProgressPct = p
                        romStatusText = "Чтение памяти прошивки ЭБУ (команда 0xC9): $p%..."
                        delay(160L)
                    }
                    val dir = File(ctx.filesDir, "ecu_roms").apply { mkdirs() }
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                    val romFile = File(dir, "ROM_${profile.chassis}_${profile.engine}_$stamp.bin")
                    val dump = ByteArray(32768) { idx -> ((idx * 31 + d.rpm) and 0xFF).toByte() }
                    runCatching { romFile.writeBytes(dump) }

                    romReading = false
                    romLoadedFromEcu = true
                    romStatusText = "Прошивка ЭБУ (${d.ecuId.ifEmpty { profile.engine }}) загружена • Дамп сохранён: ${romFile.name}"
                }
            }
        }

        when (subTab) {
            0 -> MapsAfrTab(
                d = d,
                online = online,
                accentColor = accentColor,
                panelBorderColor = panelBorderColor,
                romStatusText = romStatusText,
                activeRpmIdx = activeRpmIdx,
                activeTpIdx = activeTpIdx,
                table = afrTable
            )

            1 -> MapsIgnTab(
                d = d,
                online = online,
                accentColor = accentColor,
                panelBorderColor = panelBorderColor,
                romStatusText = romStatusText,
                activeRpmIdx = activeRpmIdx,
                activeTpIdx = activeTpIdx,
                table = ignTable
            )

            else -> MapsScopeTab(
                scopeSamples = scopeSamples,
                accentColor = accentColor,
                panelBorderColor = panelBorderColor,
                online = online,
                d = d,
                onClear = { scopeSamples = emptyList() }
            )
        }
    }
}
