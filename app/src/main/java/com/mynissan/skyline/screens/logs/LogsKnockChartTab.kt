package com.mynissan.skyline.screens.logs

import android.content.Context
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynissan.skyline.KnockEvent
import com.mynissan.skyline.KnockTracePoint
import com.mynissan.skyline.LogsOutlineBtn
import com.mynissan.skyline.SensorTile
import com.mynissan.skyline.listKnockFiles
import com.mynissan.skyline.saveKnockFile
import java.io.File

@Composable
fun ColumnScope.LogsKnockChartTab(
    ctx: Context,
    accentColor: Color,
    panelBorderColor: Color,
    knockActive: Boolean,
    knockRetardDeg: Int,
    timingDeg: Float,
    maxRecordedRetard: Int,
    knockEvents: List<KnockEvent>,
    tracePoints: List<KnockTracePoint>,
    carTitle: String,
    onKnockArchiveFilesChange: (List<File>) -> Unit,
    onStatusTextChange: (String) -> Unit
) {
    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "КОНТРОЛЬ ДЕТОНАЦИИ",
                color = Color(0xFF94A3B8),
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.6.sp
            )
            SensorTile(
                "ТЕКУЩИЙ СТАТУС",
                if (knockActive) "ДЕТОНАЦИЯ (-${knockRetardDeg}°)" else "НОРМА (0°)",
                knockActive
            )
            SensorTile("МАКС. ОТКАТ УОЗ", "-$maxRecordedRetard °", maxRecordedRetard > 0)
            SensorTile("ВСПЫШЕК ЗА ПОЕЗДКУ", "${knockEvents.size} шт.", knockEvents.isNotEmpty())
            LogsOutlineBtn("СОХРАНИТЬ ОТЧЁТ", false, accentColor, Modifier.fillMaxWidth()) {
                val name = saveKnockFile(ctx, carTitle, knockEvents, maxRecordedRetard)
                onKnockArchiveFilesChange(listKnockFiles(ctx))
                onStatusTextChange("Сохранено: $name")
            }
        }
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("● ОТКАТ УОЗ (0…15°)", color = Color(0xFFEF4444), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                Text("● НАГРУЗКА LOAD TP (0…14 мс)", color = accentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                Spacer(Modifier.weight(1f))
                Text("УОЗ: %.1f°".format(timingDeg), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
                if (tracePoints.size < 2) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "Ожидание данных с ЭБУ для построения графика детонации...",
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
                                listOf("15°", "12°", "9°", "6°", "3°", "0°").forEach { lbl ->
                                    Text(lbl, color = Color(0xFFFCA5A5), fontSize = 9.sp, fontWeight = FontWeight.Bold)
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
                                val loadPath = Path()
                                val knockPath = Path()
                                tracePoints.forEachIndexed { i, pt ->
                                    val x = i * stepX
                                    val yLoad = h - ((pt.loadTpMs / 14f).coerceIn(0f, 1f)) * h
                                    val yKnock = h - ((pt.retardDeg / 15f).coerceIn(0f, 1f)) * h
                                    if (i == 0) {
                                        loadPath.moveTo(x, yLoad)
                                        knockPath.moveTo(x, yKnock)
                                    } else {
                                        loadPath.lineTo(x, yLoad)
                                        knockPath.lineTo(x, yKnock)
                                    }
                                    if (pt.retardDeg > 0f) {
                                        drawLine(
                                            color = Color(0xFFEF4444).copy(alpha = 0.35f),
                                            start = Offset(x, h),
                                            end = Offset(x, yKnock),
                                            strokeWidth = 3f,
                                            cap = StrokeCap.Round
                                        )
                                    }
                                }
                                drawPath(loadPath, accentColor, style = Stroke(width = 2.8f))
                                drawPath(knockPath, Color(0xFFEF4444), style = Stroke(width = 3.8f))
                            }
                            Column(
                                modifier = Modifier.fillMaxHeight().padding(start = 6.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                                horizontalAlignment = Alignment.Start
                            ) {
                                listOf("14 мс", "11", "8", "5", "3", "0").forEach { lbl ->
                                    Text(lbl, color = accentColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 30.dp, top = 3.dp),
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
