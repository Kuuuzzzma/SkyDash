package com.mynissan.skyline.screens.fuel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.mynissan.skyline.FuelTabBtn
import com.mynissan.skyline.FuelTracePoint

@Composable
internal fun ColumnScope.FuelConsumptionChartTab(
    traceList: List<FuelTracePoint>,
    accentColor: Color,
    onClearTrace: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Живой график расхода и впрыска. Размер задаётся вызывающей стороной.
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("● РАСХОД", color = accentColor, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        Text("● ВПРЫСК", color = Color(0xFFFBBF24), fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        Spacer(Modifier.weight(1f))
        FuelTabBtn("СБРОС", false, accentColor) { onClearTrace() }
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
        if (traceList.size < 2) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Ожидание данных движения для построения графика расхода...",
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
                        listOf("30 л", "24", "18", "12", "6", "0").forEach { lbl ->
                            Text(lbl, color = accentColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Canvas(Modifier.weight(1f).fillMaxHeight()) {
                        val w = size.width
                        val h = size.height
                        for (g in 0..5) {
                            val y = h * (g / 5f)
                            drawLine(Color(0xFF1E293B), Offset(0f, y), Offset(w, y), 1f)
                        }
                        for (v in 0..4) {
                            val x = w * (v / 4f)
                            drawLine(Color(0xFF1E293B), Offset(x, 0f), Offset(x, h), 1f)
                        }
                        val stepX = w / 89f
                        val fuelPath = Path()
                        val injPath = Path()
                        traceList.forEachIndexed { i, pt ->
                            val x = i * stepX
                            val yFuel = h - ((pt.l100 / 30f).coerceIn(0f, 1f)) * h
                            val yInj = h - ((pt.injMs / 20f).coerceIn(0f, 1f)) * h
                            if (i == 0) {
                                fuelPath.moveTo(x, yFuel)
                                injPath.moveTo(x, yInj)
                            } else {
                                fuelPath.lineTo(x, yFuel)
                                injPath.lineTo(x, yInj)
                            }
                        }
                        drawPath(injPath, Color(0xFFFBBF24), style = Stroke(width = 2.5f))
                        drawPath(fuelPath, accentColor, style = Stroke(width = 3.2f))
                    }
                    Column(
                        modifier = Modifier.fillMaxHeight().padding(start = 6.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.Start
                    ) {
                        listOf("20 мс", "16", "12", "8", "4", "0").forEach { lbl ->
                            Text(lbl, color = Color(0xFFFBBF24), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 26.dp, end = 28.dp, top = 3.dp),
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
