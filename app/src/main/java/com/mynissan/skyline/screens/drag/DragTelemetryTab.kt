package com.mynissan.skyline.screens.drag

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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynissan.skyline.DragHelpBtn
import com.mynissan.skyline.DragHelpInfo
import com.mynissan.skyline.DragRunRecord
import com.mynissan.skyline.RbTelemetry
import com.mynissan.skyline.rememberAppAccentColor
import com.mynissan.skyline.rememberAppBorderColor

@Composable
internal fun DragTelemetryTab(
    d: RbTelemetry,
    best0to60: Float?,
    last0to60: Float?,
    best100to200: Float?,
    last100to200: Float?,
    runHistory: List<DragRunRecord>,
    onShowHelp: (DragHelpInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    val showHelp: (String, String, String) -> Unit = { title, badge, body ->
        onShowHelp(DragHelpInfo(title, badge, body))
    }
    val isReadyToLaunch = d.speedKmh <= 1 && d.coolantC >= 70 && !d.knockActive
    val statusText = when {
        !d.connected && !d.demoMode -> "Нет связи с ЭБУ: подключите адаптер или включите ДЕМО в настройках"
        d.knockActive -> "ВНИМАНИЕ: зафиксирована детонация (откат -${d.knockRetardDeg}°), проверьте топливо и буст!"
        d.coolantC < 70 -> "Мотор ещё не прогрет (ОЖ ${d.coolantC} °C): дождитесь 75 °C перед полным газом"
        d.speedKmh <= 1 -> "АВТОМОБИЛЬ НА СТАРТЕ (0 км/ч) — таймеры 0–60, 0–100 и 402 м взведены"
        else -> "ЗАЕЗД В ПРОЦЕССЕ • Скорость: ${d.speedKmh} км/ч • Обороты: ${d.rpm} об/мин"
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(if (isReadyToLaunch) Color(0xFF0F2922) else Color(0xFF161B26))
                .border(1.dp, if (isReadyToLaunch) Color(0xFF22C55E) else rememberAppBorderColor(), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                statusText,
                color = if (isReadyToLaunch) Color(0xFF4ADE80) else Color(0xFFCBD5E1),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            DragHelpBtn {
                showHelp(
                    "Как работают замеры разгона и квотера",
                    "Автоматический запуск таймеров по датчику скорости VSS",
                    "• Таймеры 0–60, 0–100 и 402 м запускаются автоматически в момент начала движения с 0 км/ч.\n" +
                            "• Таймер 100–200 км/ч запускается автоматически при прохождении отметки 100 км/ч ходом.\n" +
                            "• Для повторного заезда с места достаточно полностью остановить автомобиль (0 км/ч) — текущий таймер сбросится, а лучший результат сохранится."
                )
            }
        }

        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1.45f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DragDisciplineCard(
                        title = "0 – 60 КМ/Ч (ЗАЦЕП)",
                        bestText = best0to60?.let { "%.2f с".format(it) } ?: "—",
                        lastText = last0to60?.let { "Посл: %.2f с".format(it) } ?: "Ожидание старта",
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    DragDisciplineCard(
                        title = "0 – 100 КМ/Ч",
                        bestText = d.best0to100Sec?.let { "%.2f с".format(it) } ?: "—",
                        lastText = d.last0to100Sec?.let { "Посл: %.2f с".format(it) } ?: "Ожидание старта",
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DragDisciplineCard(
                        title = "100 – 200 КМ/Ч (ХОДОМ)",
                        bestText = best100to200?.let { "%.2f с".format(it) } ?: "—",
                        lastText = last100to200?.let { "Посл: %.2f с".format(it) } ?: "Разгон со 100 км/ч",
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    DragDisciplineCard(
                        title = "402 МЕТРА (1/4 МИЛИ)",
                        bestText = d.last402mSec?.let { "%.2f с".format(it) } ?: "—",
                        lastText = d.trapSpeed402?.let { "Выход: $it км/ч" } ?: "Квотер с места",
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }

            Column(
                Modifier
                    .weight(0.95f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF161B26))
                    .border(1.dp, rememberAppBorderColor(), RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "ИСТОРИЯ ЗАЕЗДОВ СЕССИИ",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.6.sp
                )
                if (runHistory.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            "Выполните разгон — результаты появятся здесь",
                            color = Color(0xFF64748B),
                            fontSize = 11.sp
                        )
                    }
                } else {
                    Column(
                        Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        runHistory.forEach { rec ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xFF0F172A))
                                    .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(7.dp))
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(rec.title, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    Text(rec.timeLabel, color = Color(0xFF64748B), fontSize = 9.sp)
                                }
                                Text(rec.valueText, color = rememberAppAccentColor(), fontSize = 11.sp, fontWeight = FontWeight.Black)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DragDisciplineCard(
    title: String,
    bestText: String,
    lastText: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .clip(RoundedCornerShape(11.dp))
            .background(Color(0xFF161B26))
            .border(1.dp, rememberAppBorderColor(), RoundedCornerShape(11.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            title,
            color = Color(0xFF94A3B8),
            fontSize = 10.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            bestText,
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1
        )
        Text(
            lastText,
            color = rememberAppAccentColor(),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
