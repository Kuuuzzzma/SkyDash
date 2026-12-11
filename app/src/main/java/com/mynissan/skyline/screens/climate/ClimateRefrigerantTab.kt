package com.mynissan.skyline.screens.climate

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.mynissan.skyline.ClimateTelemetry
import com.mynissan.skyline.RbTelemetry
import com.mynissan.skyline.rememberAppAccentColor
import com.mynissan.skyline.rememberAppBorderColor

@Composable
internal fun ClimateRefrigerantTab(
    d: RbTelemetry,
    clim: ClimateTelemetry,
    diag: RefrigerantDiagnosis,
    onShowHelp: (ClimateHelpItem) -> Unit
) {
    // Подвкладка 1: Контроль фреона/утечек + 6 датчиков блока климата
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val (cardBg, cardBorder, badgeColor) = when (diag.level) {
            RefrigerantStatusLevel.OK -> Triple(Color(0xFF0F2922), Color(0xFF22C55E), Color(0xFF4ADE80))
            RefrigerantStatusLevel.LOW_CHARGE -> Triple(Color(0xFF2D220B), Color(0xFFF59E0B), Color(0xFFFBBF24))
            RefrigerantStatusLevel.LEAK_OR_LOCKED -> Triple(Color(0xFF450A0A), Color(0xFFEF4444), Color(0xFFFCA5A5))
            RefrigerantStatusLevel.OFF -> Triple(Color(0xFF161B26), rememberAppBorderColor(), Color(0xFF94A3B8))
        }

        // Карточка контроля фреона R134a и утечек
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "КОНТРОЛЬ ФРЕОНА R134a И ДАВЛЕНИЯ:",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.6.sp
                )
                Text(
                    diag.headline,
                    color = badgeColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    Modifier
                        .size(19.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1E293B))
                        .border(1.dp, Color(0xFF475569), CircleShape)
                        .clickable {
                            onShowHelp(
                                ClimateHelpItem(
                                    "Как проверить уровень фреона R134a на Skyline",
                                    "Визуальная проверка через смотровой глазок ресивера + телеметрия Consult",
                                    "1. Заведите мотор, включите A/C на максимум холода и вентилятор на максимум.\n" +
                                            "2. Откройте капот и посмотрите в стеклянный глазок на ресивере-осушителе (рядом с фарой и радиатором):\n" +
                                            "• Прозрачный поток без пузырей (пузырьки мелькают только при включении муфты) — уровень фреона в норме.\n" +
                                            "• Постоянная белая пена или множество пузырьков — в системе мало фреона, есть утечка.\n" +
                                            "• Совсем пусто и муфта не щёлкает — фреон вышел полностью, сработала защита по низкому давлению."
                                )
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("?", color = Color(0xFFCBD5E1), fontSize = 10.sp, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false)
                }
            }
            Text(
                diag.explanation,
                color = Color(0xFFE2E8F0),
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }

        // Сетка 3x2 датчиков климата и контура кондиционера
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, rememberAppBorderColor(), RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "ТЕЛЕМЕТРИЯ БЛОКА КЛИМАТА И КОНТУРА A/C",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.7.sp,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    clim.statusMessage,
                    color = rememberAppAccentColor(),
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ClimateSensorBox(
                    title = "Испаритель A/C",
                    value = clim.evapTempC?.let { "$it °C" } ?: "—",
                    hint = "Норма при A/C: +2…+6 °C",
                    warn = d.flagAcSwitch && (clim.evapTempC ?: 0) > 12,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                ClimateSensorBox(
                    title = "Температура в салоне",
                    value = clim.cabinTempC?.let { "$it °C" } ?: "—",
                    hint = "Датчик у рулевой колонки",
                    warn = false,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                ClimateSensorBox(
                    title = "Температура на улице",
                    value = clim.ambientTempC?.let { (if (it > 0) "+$it °C" else "$it °C") } ?: "—",
                    hint = "Датчик перед радиатором",
                    warn = false,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }

            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ClimateSensorBox(
                    title = "Муфта компрессора",
                    value = if (d.flagAcRelay) "ВКЛЮЧЕНА" else if (d.flagAcSwitch) "БЛОК / ПАУЗА" else "ВЫКЛ",
                    hint = if (d.flagAcSwitch) "Кнопка A/C нажата" else "Кнопка A/C отжата",
                    warn = d.flagAcSwitch && !d.flagAcRelay && d.rpm > 500,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                ClimateSensorBox(
                    title = "Заслонка тепло/холод",
                    value = clim.mixDoorPct?.let { "$it %" } ?: "—",
                    hint = "0% холод • 100% печка",
                    warn = false,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                ClimateSensorBox(
                    title = "Вентилятор и солнце",
                    value = "${clim.blowerSpeedStep ?: "—"} ск. / ${clim.sunLoadPct ?: "—"}%",
                    hint = "Ступень обдува / фотодатчик",
                    warn = false,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }
    }
}
