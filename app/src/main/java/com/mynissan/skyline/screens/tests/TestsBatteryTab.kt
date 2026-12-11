package com.mynissan.skyline.screens.tests

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynissan.skyline.RbTelemetry
import com.mynissan.skyline.SensorTile

private fun estimateBatterySoc(volts: Float): Int {
    return when {
        volts >= 12.70f -> 100
        volts >= 12.50f -> 85
        volts >= 12.30f -> 65
        volts >= 12.10f -> 45
        volts >= 11.90f -> 25
        volts > 0f -> 10
        else -> 0
    }
}

@Composable
internal fun TestsBatteryTab(
    d: RbTelemetry,
    accentColor: Color,
    panelBorderColor: Color,
    online: Boolean,
    battHistory: List<Float>,
    minBattVolts: Float,
    maxBattVolts: Float,
    restPreStartVolts: Float,
    crankDropMinVolts: Float,
    onBattHistoryChange: (List<Float>) -> Unit,
    onRestPreStartVoltsChange: (Float) -> Unit,
    onCrankDropMinVoltsChange: (Float) -> Unit
) {
    // Вкладка 2: АКБ и зарядка (левый столбец: 4 карточки друг под другом; правый столбец: график)
    val curV = if (online) d.batteryV else 0f
    val engineRunning = online && d.rpm > 450
    val restV = if (restPreStartVolts > 1f) restPreStartVolts else if (!engineRunning && curV > 1f) curV else 0f
    val socPct = estimateBatterySoc(if (restV > 1f) restV else 12.6f)
    val restStr = when {
        !online -> "—"
        restV > 1f -> "%.2f В (заряд ~%d%%)".format(restV, socPct)
        else -> "Замеряется до пуска ДВС"
    }
    val (crankStr, crankWarn) = when {
        !online -> "—" to false
        crankDropMinVolts <= 1f -> "Ожидание запуска стартером" to false
        crankDropMinVolts >= 10.2f -> "%.2f В (норма > 10.2 В)".format(crankDropMinVolts) to false
        crankDropMinVolts >= 9.5f -> "%.2f В (пониженная, зарядите АКБ)".format(crankDropMinVolts) to false
        else -> "%.2f В (критическая просадка < 9.5 В)".format(crankDropMinVolts) to true
    }
    val (genStr, genWarn) = when {
        !online -> "—" to false
        !engineRunning -> "Нет (двигатель остановлен)" to false
        curV < 13.3f -> "%.2f В — НЕДОЗАРЯД (проверьте генератор)".format(curV) to true
        curV > 14.8f -> "%.2f В — ПЕРЕЗАРЯД (реле-регулятор)".format(curV) to true
        else -> "%.2f В — НОРМА (13.6–14.5 В)".format(curV) to false
    }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Левый столбец: 5 карточек (включая «МИН./МАКС. ЗА СЕССИЮ») друг под другом + кнопки внизу
        Column(
            Modifier
                .weight(1.2f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SensorTile(
                    label = "НАПРЯЖЕНИЕ В БОРТОВОЙ СЕТИ",
                    value = if (online) "%.2f В".format(curV) else "—",
                    warn = online && (curV < 12.1f || curV > 14.8f)
                )
                SensorTile(
                    label = "МИН./МАКС. ЗА СЕССИЮ",
                    value = if (online && minBattVolts < 50f) "%.2f В / %.2f В".format(minBattVolts, maxBattVolts) else "—",
                    warn = false
                )
                SensorTile(
                    label = "НАПРЯЖЕНИЕ В ПОКОЕ",
                    value = restStr,
                    warn = online && restV in 1.1f..12.1f
                )
                SensorTile(
                    label = "ПРОСАДКА ПРИ ЗАПУСКЕ",
                    value = crankStr,
                    warn = crankWarn
                )
                SensorTile(
                    label = "ЗАРЯДКА ОТ ГЕНЕРАТОРА",
                    value = genStr,
                    warn = genWarn
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TestOutlineBtn(
                    text = "ТЕСТ ПУСКА",
                    active = false,
                    accent = accentColor,
                    modifier = Modifier.weight(1f)
                ) {
                    onRestPreStartVoltsChange(12.65f)
                    onCrankDropMinVoltsChange(10.45f)
                    onBattHistoryChange((battHistory + listOf(12.65f, 10.45f, 11.4f, 13.95f, 14.1f)).takeLast(90))
                }
                TestOutlineBtn(
                    text = "СБРОСИТЬ",
                    active = false,
                    accent = accentColor,
                    danger = true,
                    modifier = Modifier.weight(1f)
                ) {
                    onRestPreStartVoltsChange(0f)
                    onCrankDropMinVoltsChange(0f)
                    onBattHistoryChange(emptyList())
                }
            }
        }

        // Правый столбец: График напряжения бортовой сети (9.0..16.0 В) с осями координат
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "ГРАФИК НАПРЯЖЕНИЯ БОРТОВОЙ СЕТИ (9…16 В)",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    if (online) "%.2f В".format(curV) else "—",
                    color = Color(0xFF4ADE80),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black
                )
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color(0xFF060911))
                    .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(9.dp))
                    .padding(8.dp)
            ) {
                if (battHistory.size < 2) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "Ожидание данных напряжения с ЭБУ...",
                            color = Color(0xFF64748B),
                            fontSize = 11.sp
                        )
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        Row(Modifier.weight(1f).fillMaxWidth()) {
                            Column(
                                modifier = Modifier.fillMaxHeight().padding(end = 6.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                                horizontalAlignment = Alignment.End
                            ) {
                                listOf("16.0В", "14.6В", "13.2В", "11.8В", "10.4В", "9.0В").forEach { lbl ->
                                    Text(lbl, color = Color(0xFF4ADE80), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Canvas(Modifier.weight(1f).fillMaxHeight()) {
                                val w = size.width
                                val h = size.height
                                for (g in 0..5) {
                                    val y = h * (g / 5f)
                                    drawLine(Color(0xFF1E293B), Offset(0f, y), Offset(w, y), 1f)
                                }
                                val yCharge = h - ((13.6f - 9.0f) / 7.0f) * h
                                drawLine(accentColor.copy(alpha = 0.45f), Offset(0f, yCharge), Offset(w, yCharge), 1.5f)
                                val stepX = w / 89f
                                val voltPath = Path()
                                battHistory.forEachIndexed { i, v ->
                                    val x = i * stepX
                                    val norm = ((v - 9.0f) / 7.0f).coerceIn(0f, 1f)
                                    val y = h - norm * h
                                    if (i == 0) voltPath.moveTo(x, y) else voltPath.lineTo(x, y)
                                }
                                drawPath(voltPath, Color(0xFF4ADE80), style = Stroke(width = 3.2f))
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 34.dp, top = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            listOf("-20 с", "-15 с", "-10 с", "-5 с", "Сейчас").forEach { tLbl ->
                                Text(tLbl, color = Color(0xFF64748B), fontSize = 9.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
