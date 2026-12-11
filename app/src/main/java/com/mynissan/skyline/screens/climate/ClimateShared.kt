package com.mynissan.skyline.screens.climate

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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

internal data class ClimateHelpItem(
    val title: String,
    val subtitle: String,
    val body: String
)

internal enum class RefrigerantStatusLevel {
    OK, LOW_CHARGE, LEAK_OR_LOCKED, OFF
}

internal data class RefrigerantDiagnosis(
    val level: RefrigerantStatusLevel,
    val headline: String,
    val explanation: String
)

internal fun evaluateRefrigerantHealth(d: RbTelemetry, clim: ClimateTelemetry): RefrigerantDiagnosis {
    if (!d.connected && !d.demoMode) {
        return RefrigerantDiagnosis(
            RefrigerantStatusLevel.OFF,
            "Нет связи с ЭБУ двигателя",
            "Подключите адаптер Consult и заведите двигатель, чтобы проверить работу кондиционера и давление фреона."
        )
    }
    if (!d.flagAcSwitch) {
        val evapInfo = clim.evapTempC?.let { " Температура испарителя сейчас $it °C." } ?: ""
        return RefrigerantDiagnosis(
            RefrigerantStatusLevel.OFF,
            "Кондиционер выключен (A/C OFF)",
            "Нажмите кнопку A/C в салоне на заведённом моторе для автоматической проверки давления и эффективности охлаждения.$evapInfo"
        )
    }

    // 1. Запрос A/C есть, мотор работает, но реле компрессора не включилось
    if (d.rpm > 500 && !d.flagAcRelay && d.tpsPct < 75f && d.coolantC < 105) {
        return RefrigerantDiagnosis(
            RefrigerantStatusLevel.LEAK_OR_LOCKED,
            "УТЕЧКА ФРЕОНА ИЛИ БЛОКИРОВКА ПО ДАВЛЕНИЮ",
            "Кнопка A/C нажата, но ЭБУ не включает муфту компрессора. Чаще всего цепь разорвана датчиком давления на ресивере из-за падения давления хладагента ниже 2.0 бар (утечка R134a) либо обрыва термопредохранителя муфты."
        )
    }

    // 2. Компрессор включён, оцениваем температуру испарителя (если блок 0xDC ответил)
    val evap = clim.evapTempC
    val amb = clim.ambientTempC ?: 22
    if (evap != null) {
        return when {
            evap <= 8 -> RefrigerantDiagnosis(
                RefrigerantStatusLevel.OK,
                "УРОВЕНЬ ФРЕОНА И ДАВЛЕНИЕ В НОРМЕ",
                "Компрессор активен, испаритель эффективно охлаждается до +$evap °C (при температуре на улице $amb °C). Утечек не выявлено."
            )
            evap in 9..14 -> RefrigerantDiagnosis(
                RefrigerantStatusLevel.LOW_CHARGE,
                "ВОЗМОЖЕН НЕДОСТАТОК ФРЕОНА R134a",
                "Компрессор работает, но температура испарителя держится на уровне +$evap °C (норма +2…+6 °C). Если кондиционер включён больше 2 минут, рекомендуется дозаправка хладагента или промывка радиатора (конденсора)."
            )
            else -> RefrigerantDiagnosis(
                RefrigerantStatusLevel.LEAK_OR_LOCKED,
                "КРИТИЧЕСКИ МАЛО ФРЕОНА / НЕТ ОХЛАЖДЕНИЯ",
                "Компрессор включён, но испаритель остаётся тёплым (+$evap °C). В системе недостаточно жидкого фреона для кипения в испарителе либо неисправен клапан ТРВ."
            )
        }
    }

    // 3. Блок 0xDC не отвечает (например R32/R33 без шины климата), но по ЭБУ муфта включена
    return RefrigerantDiagnosis(
        RefrigerantStatusLevel.OK,
        "КОМПРЕССОР A/C ВКЛЮЧЁН (ДАВЛЕНИЕ В ДОПУСКЕ)",
        "Датчик давления разрешил запуск муфты компрессора. Для точной оценки количества фреона проверьте смотровой глазок на ресивере-осушителе (нажмите «?» справа)."
    )
}

@Composable
internal fun ClimateOutlineBtn(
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
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun ClimateSensorBox(
    title: String,
    value: String,
    hint: String,
    warn: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (warn) Color(0xFF450A0A) else Color(0xFF0F172A))
            .border(1.dp, if (warn) Color(0xFFEF4444) else Color(0xFF1E293B), RoundedCornerShape(9.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = Color(0xFF94A3B8), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = if (warn) Color(0xFFFCA5A5) else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black, maxLines = 1)
        Text(hint, color = Color(0xFF64748B), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
