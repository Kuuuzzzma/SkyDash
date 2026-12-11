package com.mynissan.skyline.screens.gearbox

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
import com.mynissan.skyline.AtHelpInfo
import com.mynissan.skyline.RbTelemetry
import com.mynissan.skyline.rememberAppAccentColor
import com.mynissan.skyline.rememberAppBorderColor

@Composable
internal fun GearboxTelemetryTab(
    d: RbTelemetry,
    slipRpm: Int?,
    atfBg: Color,
    atfBorder: Color,
    atfColor: Color,
    atfVerdict: String,
    onShowHelp: (AtHelpInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    val showHelp: (String, String, String) -> Unit = { title, normalValue, description ->
        onShowHelp(AtHelpInfo(title, normalValue, description))
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Карточка теплового состояния масла ATF
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(atfBg)
                .border(1.dp, atfBorder, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "СОСТОЯНИЕ ATF:",
                color = Color(0xFF94A3B8),
                fontSize = 10.sp,
                fontWeight = FontWeight.Black
            )
            Text(
                atfVerdict,
                color = atfColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            AtHelpButton {
                showHelp(
                    "Температура и состояние рабочей жидкости ATF",
                    "Рабочая температура: 60–95 °C • Перегрев: выше 110 °C",
                    "Датчик температуры ATF расположен в поддоне АКПП. При превышении 110 °C масло быстро окисляется и теряет фрикционные свойства. Если температура часто поднимается выше 100 °C при активной езде, рекомендуется установить дополнительный радиатор охлаждения АКПП."
                )
            }
        }

        // Сетка 3x2 ключевых показателей АКПП и гидротрансформатора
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
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AtMetricCard(
                    title = "Текущая передача",
                    value = d.gear?.let { "$it-я передача (${d.range})" } ?: d.range,
                    hint = "ЭБУ АКПП: ${d.tcuId}",
                    warn = false,
                    onHelp = {
                        showHelp(
                            "Текущая ступень АКПП и диапазон селектора",
                            "1–4 передачи вперёд (или 1–5 на 5AT)",
                            "Показывает фактическую включённую ступень, выбранную блоком управления трансмиссией (TCU). Если коробка застряла на 3-й передаче и не переключается — она перешла в аварийный режим (Limp Mode), проверьте ошибки во вкладке «Ошибки → АКПП»."
                        )
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )

                AtMetricCard(
                    title = "Проскальзывание ГДТ",
                    value = slipRpm?.let { "$it об/мин" } ?: "—",
                    hint = d.turbineRpm?.let { "Турбина: $it / ДВС: ${d.rpm}" } ?: "Разница ДВС и турбины",
                    warn = (slipRpm ?: 0) > 200 && d.lockUpPct > 50f,
                    onHelp = {
                        showHelp(
                            "Проскальзывание гидротрансформатора (Slip RPM)",
                            "При блокировке (Lock-Up): 0–40 об/мин",
                            "Разница между оборотами коленвала двигателя и входного (турбинного) вала АКПП. При разгоне на 1–2 передаче проскальзывание естественно (умножение крутящего момента). Но при равномерной езде на 4-й передаче с активной блокировкой ГДТ разница должна падать почти до нуля."
                        )
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )

                AtMetricCard(
                    title = "Блокировка ГДТ (Lock-Up)",
                    value = "%.0f %%".format(d.lockUpPct),
                    hint = if (d.lockUpPct > 50f) "Муфта ГДТ заблокирована" else "Гидравлический режим",
                    warn = false,
                    onHelp = {
                        showHelp(
                            "Соленоид блокировки гидротрансформатора (TCC)",
                            "Включается на скорости > 60 км/ч при плавном газе",
                            "Жёстко связывает двигатель с коробкой передач на крейсерской скорости для снижения расхода топлива и нагрева масла ATF. При нажатии тормоза или резком газе блокировка мгновенно отключается."
                        )
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }

            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AtMetricCard(
                    title = "Линейное давление",
                    value = "%.0f %%".format(d.linePressurePct),
                    hint = "Регулятор давления (Line Sol.)",
                    warn = false,
                    onHelp = {
                        showHelp(
                            "Скважность соленоида линейного давления",
                            "ХХ: 25–40% • Полный газ: 85–100%",
                            "Управляет силой сжатия фрикционных пакетов. При росте нагрузки и нажатии на газ блок АКПП повышает давление, чтобы фрикционы не буксовали. Резкие пинки при переключении часто связаны с загрязнением этого соленоида или неверным сигналом TPS."
                        )
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )

                AtMetricCard(
                    title = "Температура масла ATF",
                    value = d.atfC?.let { "$it °C" } ?: "—",
                    hint = "Норма: 60–95 °C",
                    warn = (d.atfC ?: 0) > 110,
                    onHelp = {
                        showHelp(
                            "Датчик температуры ATF в поддоне АКПП",
                            "Норма: 60–95 °C • Критично: > 110 °C",
                            "По температуре ATF блок управления корректирует моменты переключения передач и разрешает блокировку гидротрансформатора (пока масло холоднее ~40 °C, 4-я передача и блокировка могут быть временно ограничены)."
                        )
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )

                AtMetricCard(
                    title = "TPS и питание TCU",
                    value = "%.2f В • %.1f В".format(d.tcuTpsVolts, d.tcuBatteryV),
                    hint = "Дроссель на АКПП / Бортсеть",
                    warn = d.tcuTpsVolts < 0.30f && d.connected,
                    onHelp = {
                        showHelp(
                            "Сигнал дросселя (TPS) и питание блока АКПП",
                            "TPS закрыт: 0.44–0.48 В • Питание: 13.7–14.4 В",
                            "Для плавных и своевременных переключений блок АКПП использует отдельный сигнал с датчика положения дроссельной заслонки. Сбитый вольтаж закрытого дросселя (выше 0.55 В или ниже 0.38 В) вызывает затягивание передач и жёсткие удары при включении D/R."
                        )
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }
    }
}

@Composable
internal fun AtHelpButton(onClick: () -> Unit) {
    Box(
        Modifier
            .size(18.dp)
            .clip(CircleShape)
            .background(Color(0xFF1E293B))
            .border(1.dp, Color(0xFF475569), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text("?", color = Color(0xFFCBD5E1), fontSize = 10.sp, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false )
    }
}

@Composable
internal fun AtMetricCard(
    title: String,
    value: String,
    hint: String,
    warn: Boolean,
    onHelp: () -> Unit,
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                title,
                color = Color(0xFF94A3B8),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            AtHelpButton(onClick = onHelp)
        }
        Text(
            value,
            color = if (warn) Color(0xFFFCA5A5) else Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            hint,
            color = Color(0xFF64748B),
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
