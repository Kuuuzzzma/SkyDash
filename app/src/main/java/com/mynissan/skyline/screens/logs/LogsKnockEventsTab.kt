package com.mynissan.skyline.screens.logs

import android.content.Context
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynissan.skyline.KnockEvent
import com.mynissan.skyline.KnockTracker
import com.mynissan.skyline.LogsOutlineBtn
import com.mynissan.skyline.listKnockFiles
import com.mynissan.skyline.saveKnockFile
import java.io.File

@Composable
fun ColumnScope.LogsKnockEventsTab(
    ctx: Context,
    accentColor: Color,
    panelBorderColor: Color,
    knockEvents: List<KnockEvent>,
    maxRecordedRetard: Int,
    carTitle: String,
    knockArchiveFilesCount: Int,
    onKnockArchiveFilesChange: (List<File>) -> Unit,
    onShowKnockArchiveChange: (Boolean) -> Unit,
    onStatusTextChange: (String) -> Unit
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "ХРОНОЛОГИЯ ВСПЫШЕК ДЕТОНАЦИИ",
                color = Color(0xFF94A3B8),
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.weight(1f)
            )
            LogsOutlineBtn("СОХРАНИТЬ В ФАЙЛ", false, accentColor) {
                val name = saveKnockFile(ctx, carTitle, knockEvents, maxRecordedRetard)
                onKnockArchiveFilesChange(listKnockFiles(ctx))
                onStatusTextChange("Сохранено: $name")
            }
            LogsOutlineBtn("АРХИВ ОТЧЁТОВ (${knockArchiveFilesCount})", false, accentColor) {
                onKnockArchiveFilesChange(listKnockFiles(ctx))
                onShowKnockArchiveChange(true)
            }
            LogsOutlineBtn("ОЧИСТИТЬ", false, accentColor, danger = true) {
                KnockTracker.clear()
                onStatusTextChange("Журнал и индикатор детонации очищены")
            }
        }
        if (knockEvents.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "Вспышек детонации за текущую поездку не зафиксировано — мотор работает чисто",
                    color = Color(0xFF64748B),
                    fontSize = 12.sp
                )
            }
        } else {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                knockEvents.forEach { ev ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0F172A))
                            .border(1.dp, Color(0xFF7F1D1D), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(ev.timeLabel, color = Color(0xFF94A3B8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text("${ev.rpm} об/мин", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text("MAF: %.2f В (%.0f г/с)".format(ev.mafVolts, ev.mafGs), color = Color(0xFFCBD5E1), fontSize = 11.sp)
                        Text("Load TP: %.1f мс".format(ev.loadTpMs), color = Color(0xFFCBD5E1), fontSize = 11.sp)
                        Text("Откат УОЗ: -${ev.retardDeg}°", color = Color(0xFFFCA5A5), fontSize = 11.sp, fontWeight = FontWeight.Black)
                    }
                }
            }
        }
    }
}
