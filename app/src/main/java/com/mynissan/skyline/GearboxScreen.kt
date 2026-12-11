package com.mynissan.skyline

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynissan.skyline.screens.gearbox.GearboxServiceTab
import com.mynissan.skyline.screens.gearbox.GearboxTelemetryTab

internal data class AtHelpInfo(
    val title: String,
    val normalValue: String,
    val description: String
)

@Composable
private fun AtOutlineBtn(
    text: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val accent = rememberAppAccentColor()
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) accent.copy(alpha = 0.16f) else Color(0xFF0F172A))
            .border(if (active) 1.5.dp else 1.dp, if (active) accent else Color(0xFF334155), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (active) Color.White else Color(0xFFCBD5E1),
            fontSize = 10.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}


@Composable
fun GearboxTabScreen(d: RbTelemetry) {
    var subTab by remember { mutableIntStateOf(0) }
    var helpDialog by remember { mutableStateOf(null as AtHelpInfo?) }

    helpDialog?.let { info ->
        AlertDialog(
            onDismissRequest = { helpDialog = null },
            containerColor = Color(0xFF161B26),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFE2E8F0),
            title = {
                Text(info.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
            },
            text = {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0F172A))
                            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(8.dp))
                            .padding(8.dp)
                    ) {
                        Text("НОРМА ДЛЯ АКПП NISSAN:", color = rememberAppAccentColor(), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false )
                        Text(info.normalValue, color = Color.White, fontSize = 11.sp)
                    }
                    Text(info.description, fontSize = 12.sp, lineHeight = 16.sp, color = Color(0xFFCBD5E1))
                }
            },
            confirmButton = {
                AtOutlineBtn("ПОНЯТНО", active = true) { helpDialog = null }
            }
        )
    }

    // Расчёт проскальзывания гидротрансформатора (разница оборотов ДВС и турбинного вала АКПП)
    val slipRpm = remember(d.rpm, d.turbineRpm) {
        val turb = d.turbineRpm
        if (turb != null && d.rpm > 500) (d.rpm - turb).coerceAtLeast(0) else null
    }

    // Оценка теплового состояния масла ATF
    val atfTemp = d.atfC
    val accentCol = rememberAppAccentColor()
    val borderCol = rememberAppBorderColor()
    val (atfBg, atfBorder, atfColor, atfVerdict) = remember(atfTemp, d.connected) {
        when {
            atfTemp == null -> listOf(Color(0xFF161B26), borderCol, Color(0xFF94A3B8), "Датчик ATF не отвечает (проверьте связь с TCU 0xEA)")
            atfTemp < 45 -> listOf(Color(0xFF0F1E36), accentCol, accentCol, "Масло ATF холодное ($atfTemp °C): избегайте резких ускорений до прогрева коробки")
            atfTemp in 45..95 -> listOf(Color(0xFF0F2922), Color(0xFF22C55E), Color(0xFF4ADE80), "Рабочая температура ATF в норме ($atfTemp °C): оптимальная вязкость и давление в пакетах")
            atfTemp in 96..110 -> listOf(Color(0xFF2D220B), Color(0xFFF59E0B), Color(0xFFFBBF24), "Повышенная температура ATF ($atfTemp °C): высокая нагрузка, рекомендуется остудить коробку на плавном ходу")
            else -> listOf(Color(0xFF450A0A), Color(0xFFEF4444), Color(0xFFFCA5A5), "ПЕРЕГРЕВ МАСЛА ATF ($atfTemp °C): снизьте нагрузку во избежание подгорания фрикционов!")
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Верхняя полоса селектора передач (P R N D 2 1) и переключатель подвкладок
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, rememberAppBorderColor(), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Индикатор селектора P R N D 2 1
            val positions = listOf("P", "R", "N", "D", "2", "1")
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                positions.forEach { pos ->
                    val isSelected = d.range.contains(pos, ignoreCase = true) ||
                            (pos == "P" && d.range.contains("P/N"))
                    Box(
                        Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isSelected) rememberAppAccentColor().copy(alpha = 0.22f) else Color(0xFF0F172A))
                            .border(1.dp, if (isSelected) rememberAppAccentColor() else Color(0xFF1E293B), RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            pos,
                            color = if (isSelected) Color.White else Color(0xFF64748B),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }

            Spacer(Modifier.width(4.dp))
            AtOutlineBtn("ПОКАЗАНИЯ", subTab == 0, Modifier.weight(1f)) { subTab = 0 }
            AtOutlineBtn("ОБСЛУЖИВАНИЕ", subTab == 1, Modifier.weight(1f)) { subTab = 1 }
        }
        if (subTab == 0) {
            GearboxTelemetryTab(
                d = d,
                slipRpm = slipRpm,
                atfBg = atfBg as Color,
                atfBorder = atfBorder as Color,
                atfColor = atfColor as Color,
                atfVerdict = atfVerdict as String,
                onShowHelp = { helpDialog = it },
                modifier = Modifier.weight(1f)
            )
        } else {
            GearboxServiceTab(modifier = Modifier.weight(1f))
        }
    }
}
