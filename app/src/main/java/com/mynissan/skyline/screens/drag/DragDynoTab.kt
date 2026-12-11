package com.mynissan.skyline.screens.drag

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import com.mynissan.skyline.DragHelpBtn
import com.mynissan.skyline.DragHelpInfo
import com.mynissan.skyline.LocalDynoPoint
import com.mynissan.skyline.RbTelemetry
import com.mynissan.skyline.SensorTile
import com.mynissan.skyline.rememberAppAccentColor
import com.mynissan.skyline.rememberAppBorderColor

@Composable
internal fun DragDynoTab(
    d: RbTelemetry,
    dynoMap: Map<Int, LocalDynoPoint>,
    onShowHelp: (DragHelpInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    val showHelp: (String, String, String) -> Unit = { title, badge, body ->
        onShowHelp(DragHelpInfo(title, badge, body))
    }
    val sortedDyno = remember(dynoMap) { dynoMap.values.sortedBy { it.rpm } }

    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier
                .width(290.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, rememberAppBorderColor(), RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "ПИКИ МОЩНОСТИ",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.weight(1f)
                )
                DragHelpBtn {
                    showHelp(
                        "Как снять точный график на виртуальном дино-стенде",
                        "Расчёт по реальному массовому расходу воздуха MAF (г/с)",
                        "1. В «Настройках» выберите установленный расходомер (Сток RB, Z32 80mm или Twin-MAF RB26).\n" +
                                "2. Выберите ровный прямой участок, включите 3-ю передачу на 2000 об/мин.\n" +
                                "3. Нажмите педаль газа в пол (100% TPS) и разгоняйтесь до отсечки — кривые мощности (л.с.) и момента (Н·м) построятся автоматически."
                    )
                }
            }

            SensorTile("ПИК МОЩНОСТИ", "${d.peakHp} л.с.", false)
            SensorTile("ПИК МОМЕНТА", "${d.peakTorqueNm} Н·м", false)
            SensorTile("РАСХОД MAF", "%.1f г/с".format(d.mafGs), false)
            SensorTile("ЗАГРУЗКА ФОРС.", "%.0f %%".format(d.injDutyPct), d.injDutyPct > 85f)
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, rememberAppBorderColor(), RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("● МОЩНОСТЬ: ${d.estHp} л.с.", color = rememberAppAccentColor(), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("● МОМЕНТ: ${d.estTorqueNm} Н·м", color = Color(0xFFFBBF24), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text("2000 – 8000 об/мин", color = Color(0xFF64748B), fontSize = 10.sp, maxLines = 1, softWrap = false )
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color(0xFF060911))
                    .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(9.dp))
                    .padding(10.dp)
            ) {
                if (sortedDyno.size < 2) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "Нажмите газ в пол с 2000 об/мин для построения кривых Л.С. и Н·м",
                            color = Color(0xFF64748B),
                            fontSize = 11.sp
                        )
                    }
                } else {
                    val accentCol = rememberAppAccentColor()
                    Canvas(Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        for (g in 1..4) {
                            val y = h * (g / 5f)
                            drawLine(Color(0xFF1E293B), Offset(0f, y), Offset(w, y), 1f)
                        }
                        val maxVal = maxOf(
                            sortedDyno.maxOf { it.hp },
                            sortedDyno.maxOf { it.torqueNm },
                            300f
                        ) * 1.12f
                        val hpPath = Path()
                        val tqPath = Path()
                        sortedDyno.forEachIndexed { idx, pt ->
                            val x = (((pt.rpm - 1500f) / 6500f).coerceIn(0f, 1f)) * w
                            val yHp = h - ((pt.hp / maxVal).coerceIn(0f, 1f)) * h
                            val yTq = h - ((pt.torqueNm / maxVal).coerceIn(0f, 1f)) * h
                            if (idx == 0) {
                                hpPath.moveTo(x, yHp)
                                tqPath.moveTo(x, yTq)
                            } else {
                                hpPath.lineTo(x, yHp)
                                tqPath.lineTo(x, yTq)
                            }
                        }
                        drawPath(tqPath, Color(0xFFFBBF24), style = Stroke(width = 3.2f))
                        drawPath(hpPath, accentCol, style = Stroke(width = 3.6f))
                    }
                }
            }
        }
    }
}
