package com.mynissan.skyline.screens.maps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import com.mynissan.skyline.RbTelemetry
import com.mynissan.skyline.ScopeSample

// Подвкладка «Живой осциллограф»: лямбда, УОЗ и MAF в реальном времени.
@Composable
fun ColumnScope.MapsScopeTab(
    scopeSamples: List<ScopeSample>,
    accentColor: Color,
    panelBorderColor: Color,
    online: Boolean,
    d: RbTelemetry,
    onClear: () -> Unit
) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF161B26))
            .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "● ЛЯМБДА: %.2f В".format(if (online) d.o2Volts else 0f),
                color = Color(0xFF4ADE80),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                "● УОЗ: %.1f°".format(if (online) d.timingDeg else 0f),
                color = Color(0xFFFBBF24),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                "● MAF: %.2f В".format(if (online) d.maf1Volts else 0f),
                color = accentColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.weight(1f))
            MapsTopTabBtn(
                text = "ОЧИСТИТЬ ЛЕНТУ",
                active = false,
                accent = accentColor
            ) {
                onClear()
            }
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(9.dp))
                .background(Color(0xFF0A0E17))
                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(9.dp))
                .padding(8.dp)
        ) {
            if (scopeSamples.size < 2) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "Ожидание данных с ЭБУ (включите ДЕМО или подключите кабель Consult)...",
                        color = Color(0xFF64748B),
                        fontSize = 11.sp
                    )
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        // Левая ось Y: Напряжение O2 (0..1 В) и MAF (0..5 В)
                        Column(
                            modifier = Modifier.fillMaxHeight().padding(end = 6.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.End
                        ) {
                            listOf("1.0В / 5В", "0.8 / 4В", "0.6 / 3В", "0.4 / 2В", "0.2 / 1В", "0.0 В").forEach { lbl ->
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
                            for (v in 0..4) {
                                val x = w * (v / 4f)
                                drawLine(Color(0xFF1E293B), Offset(x, 0f), Offset(x, h), 1f)
                            }
                            val stepX = w / 89f
                            val o2Path = Path()
                            val ignPath = Path()
                            val mafPath = Path()
                            scopeSamples.forEachIndexed { i, pt ->
                                val x = i * stepX
                                val yO2 = h - (pt.o2Volts.coerceIn(0f, 1f)) * h
                                val yIgn = h - ((pt.timingDeg / 45f).coerceIn(0f, 1f)) * h
                                val yMaf = h - ((pt.mafVolts / 5f).coerceIn(0f, 1f)) * h
                                if (i == 0) {
                                    o2Path.moveTo(x, yO2)
                                    ignPath.moveTo(x, yIgn)
                                    mafPath.moveTo(x, yMaf)
                                } else {
                                    o2Path.lineTo(x, yO2)
                                    ignPath.lineTo(x, yIgn)
                                    mafPath.lineTo(x, yMaf)
                                }
                            }
                            drawPath(mafPath, accentColor, style = Stroke(width = 2.6f))
                            drawPath(ignPath, Color(0xFFFBBF24), style = Stroke(width = 2.6f))
                            drawPath(o2Path, Color(0xFF4ADE80), style = Stroke(width = 3.2f))
                        }
                        // Правая ось Y: УОЗ (0..45°)
                        Column(
                            modifier = Modifier.fillMaxHeight().padding(start = 6.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.Start
                        ) {
                            listOf("45°", "36°", "27°", "18°", "9°", "0°").forEach { lbl ->
                                Text(lbl, color = Color(0xFFFBBF24), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 42.dp, end = 24.dp, top = 3.dp),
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
