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

private data class SensorRowSpec(
    val label: String,
    val value: String,
    val warn: Boolean,
    val normInfo: String,
    val detailInfo: String
)

private enum class NdsFlagState {
    OFF, ON, ERROR
}

private data class NdsRelayLamp(
    val shortCode: String,
    val fullTitle: String,
    val state: NdsFlagState,
    val statusText: String,
    val normInfo: String,
    val detailInfo: String
)

@Composable
private fun NdsTopLampBadge(
    lamp: NdsRelayLamp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val (bgCol, borderCol, dotCol, textCol) = when (lamp.state) {
        NdsFlagState.ON -> listOf(
            Color(0xFF14532D).copy(alpha = 0.75f),
            Color(0xFF22C55E),
            Color(0xFF4ADE80),
            Color.White
        )
        NdsFlagState.ERROR -> listOf(
            Color(0xFF450A0A).copy(alpha = 0.85f),
            Color(0xFFEF4444),
            Color(0xFFFCA5A5),
            Color(0xFFFCA5A5)
        )
        NdsFlagState.OFF -> listOf(
            Color(0xFF0F172A),
            Color(0xFF283044),
            Color(0xFF475569),
            Color(0xFF94A3B8)
        )
    }

    Row(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgCol)
            .border(1.dp, borderCol, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotCol)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = lamp.shortCode,
            color = textCol,
            fontSize = 10.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SensorInfoRow(
    item: SensorRowSpec,
    accent: Color,
    onHelpClick: () -> Unit
) {
    val bgCol = if (item.warn) Color(0xFF450A0A) else Color(0xFF0F172A)
    val borderCol = if (item.warn) Color(0xFFEF4444) else Color(0xFF1E293B)
    val valCol = if (item.warn) Color(0xFFFCA5A5) else Color.White

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bgCol)
            .border(1.dp, borderCol, RoundedCornerShape(8.dp))
            .clickable(onClick = onHelpClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = item.label,
            color = if (item.warn) Color(0xFFFCA5A5) else Color(0xFFCBD5E1),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = item.value,
            color = valCol,
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            softWrap = false
        )
        Box(
            Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(Color(0xFF1E293B))
                .border(1.dp, accent.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "?",
                color = Color(0xFF94A3B8),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
@Composable
fun SensorsGridScreen(d: RbTelemetry, profile: CarProfile) {
    val accentColor = rememberAppAccentColor()
    val panelBorderColor = rememberAppBorderColor()
    val online = d.connected || d.demoMode
    var selectedSensorInfo by remember { mutableStateOf(null as SensorRowSpec?) }

    selectedSensorInfo?.let { info ->
        AlertDialog(
            onDismissRequest = { selectedSensorInfo = null },
            containerColor = Color(0xFF161B26),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFE2E8F0),
            title = {
                Text(info.label, fontWeight = FontWeight.Black, fontSize = 14.sp, color = accentColor)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Текущее состояние: ${info.value}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("Эталонная норма: ${info.normInfo}", color = Color(0xFF4ADE80), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(info.detailInfo, color = Color(0xFFCBD5E1), fontSize = 11.sp, lineHeight = 15.sp)
                }
            },
            confirmButton = {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(accentColor.copy(alpha = 0.18f))
                        .border(1.dp, accentColor, RoundedCornerShape(8.dp))
                        .clickable { selectedSensorInfo = null }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text("ПОНЯТНО", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        )
    }

    // Верхняя строка плашек «Сигналы и реле ЭБУ» в стиле Nissan Data Scan (Зелёный = работа, Красный = ошибка)
    val ndsLamps = remember(d, online) {
        val engineRunning = online && d.rpm > 450

        val idleState = when {
            !online -> NdsFlagState.OFF
            d.tpsPct > 15f && d.flagIdleSwitch -> NdsFlagState.ERROR
            d.flagIdleSwitch -> NdsFlagState.ON
            else -> NdsFlagState.OFF
        }

        val startState = when {
            !online -> NdsFlagState.OFF
            d.rpm > 1200 && d.flagStartSignal -> NdsFlagState.ERROR
            d.flagStartSignal -> NdsFlagState.ON
            else -> NdsFlagState.OFF
        }

        val pnState = when {
            !online -> NdsFlagState.OFF
            d.speedKmh > 25 && d.flagParkNeutral -> NdsFlagState.ERROR
            d.flagParkNeutral -> NdsFlagState.ON
            else -> NdsFlagState.OFF
        }

        val psState = when {
            !online -> NdsFlagState.OFF
            d.flagPowerSteering -> NdsFlagState.ON
            else -> NdsFlagState.OFF
        }

        val acSwState = when {
            !online -> NdsFlagState.OFF
            d.flagAcSwitch -> NdsFlagState.ON
            else -> NdsFlagState.OFF
        }

        val acRelState = when {
            !online -> NdsFlagState.OFF
            d.flagAcSwitch && d.coolantC > 105 && d.flagAcRelay -> NdsFlagState.ERROR
            d.flagAcRelay -> NdsFlagState.ON
            else -> NdsFlagState.OFF
        }

        val fpState = when {
            !online -> NdsFlagState.OFF
            engineRunning && !d.flagFuelPump -> NdsFlagState.ERROR
            d.flagFuelPump || engineRunning -> NdsFlagState.ON
            else -> NdsFlagState.OFF
        }

        val fanState = when {
            !online -> NdsFlagState.OFF
            d.coolantC > 96 && !d.flagCoolingFan -> NdsFlagState.ERROR
            d.flagCoolingFan -> NdsFlagState.ON
            else -> NdsFlagState.OFF
        }

        val vctState = when {
            !online -> NdsFlagState.OFF
            d.flagVctSolenoid -> NdsFlagState.ON
            else -> NdsFlagState.OFF
        }

        val clState = when {
            !online -> NdsFlagState.OFF
            d.o2FaultWarn -> NdsFlagState.ERROR
            d.flagClosedLoop -> NdsFlagState.ON
            else -> NdsFlagState.OFF
        }

        listOf(
            NdsRelayLamp("КХХ", "Концевик холостого хода (Idle Switch)", idleState, if (idleState == NdsFlagState.ERROR) "ОШИБКА: замкнут при открытом газе" else if (idleState == NdsFlagState.ON) "ВКЛ (педаль отпущена)" else "ВЫКЛ (газ нажат)", "ВКЛ на ХХ, ВЫКЛ при нажатии газа", "Концевик в датчике TPS. Ошибка возникает при залипании контакта или неверной настройке TPS."),
            NdsRelayLamp("СТАРТЕР", "Сигнал стартера (Start Signal)", startState, if (startState == NdsFlagState.ERROR) "ОШИБКА: сигнал при работе ДВС" else if (startState == NdsFlagState.ON) "ВКЛ (прокрутка)" else "ВЫКЛ", "ВКЛ только при прокрутке стартером", "Сигнал с замка зажигания на ЭБУ для обогащения смеси при запуске."),
            NdsRelayLamp("P/N", "Селектор Паркинг / Нейтраль (P/N)", pnState, if (pnState == NdsFlagState.ERROR) "ОШИБКА: P/N на скорости" else if (pnState == NdsFlagState.ON) "ПАРКИНГ / N" else "ПЕРЕДАЧА", "P/N на стоянке, ВЫКЛ в движении", "Положение селектора АКПП или концевика нейтрали МКПП."),
            NdsRelayLamp("ГУР", "Нагрузка ГУР (Power Steering)", psState, if (psState == NdsFlagState.ON) "ВКЛ (руль под нагрузкой)" else "ВЫКЛ", "ВКЛ при повороте руля на месте", "Датчик давления в рейке ГУР для компенсации просадки оборотов ХХ."),
            NdsRelayLamp("A/C SW", "Кнопка кондиционера (A/C Switch)", acSwState, if (acSwState == NdsFlagState.ON) "ВКЛ (запрос климата)" else "ВЫКЛ", "ВКЛ при нажатии кнопки A/C", "Запрос от блока климат-контроля на включение компрессора."),
            NdsRelayLamp("A/C РЕЛЕ", "Реле компрессора A/C", acRelState, if (acRelState == NdsFlagState.ERROR) "ОШИБКА: не отключено при перегреве" else if (acRelState == NdsFlagState.ON) "ВКЛ (муфта замкнута)" else "ВЫКЛ", "ВКЛ при работе кондиционера", "Силовое реле включения электромагнитной муфты компрессора."),
            NdsRelayLamp("НАСОС", "Реле бензонасоса (Fuel Pump)", fpState, if (fpState == NdsFlagState.ERROR) "ОШИБКА: нет сигнала реле при работе ДВС" else if (fpState == NdsFlagState.ON) "РАБОТА (насос включён)" else "СТОП", "РАБОТА при заведённом двигателе", "Управление реле топливного насоса от блока ЭБУ."),
            NdsRelayLamp("FAN", "Вентилятор охлаждения (Cooling Fan)", fanState, if (fanState == NdsFlagState.ERROR) "ОШИБКА: не включился при > 96 °C" else if (fanState == NdsFlagState.ON) "ВКЛ (обдув радиатора)" else "ВЫКЛ", "ВКЛ при ОЖ > 95 °C или при A/C", "Управление реле электровентилятора охлаждения радиатора."),
            NdsRelayLamp("NVCS", "Фазовращатель впуска (NVCS / VCT)", vctState, if (vctState == NdsFlagState.ON) "ВКЛ (фаза смещена)" else "ВЫКЛ", "ВКЛ на средних оборотах под нагрузкой", "Соленоид изменения фаз газораспределения на впускном распредвале."),
            NdsRelayLamp("ЛЯМБДА", "Петля обратной связи лямбды (Closed Loop)", clState, if (clState == NdsFlagState.ERROR) "ОШИБКА: нет отклика датчика O2" else if (clState == NdsFlagState.ON) "ЗАКРЫТА (коррекция по O2)" else "ОТКРЫТА", "ЗАКРЫТА на ХХ и спокойной езде", "Режим коррекции топливоподачи по показаниям кислородного датчика.")
        )
    }

    val col1Items = listOf(
        SensorRowSpec(
            "Антифриз (ОЖ)",
            if (online) "${d.coolantC} °C" else "0 °C",
            online && d.coolantC > 100,
            "82–95 °C на прогретом моторе",
            "Двухконтактный датчик температуры ОЖ на верхнем патрубке ГБЦ. Выше 100 °C — перегрев."
        ),
        SensorRowSpec(
            "Масло (расч.)",
            if (online) "${d.oilTempEstC} °C" else "0 °C",
            online && d.oilTempEstC > 115,
            "85–110 °C (критично > 118 °C)",
            "Динамический расчёт температуры моторного масла по ОЖ, оборотам, нагрузке TP и маслокулеру."
        ),
        SensorRowSpec(
            "Выхлоп EGT",
            if (online) "${d.egtEstC} °C" else "0 °C",
            online && d.egtEstC > 920,
            "350–880 °C (предел 920 °C)",
            "Расчётная температура выхлопных газов перед турбиной. Резкий рост указывает на бедную смесь или поздний УОЗ."
        ),
        SensorRowSpec(
            "Напряжение АКБ",
            if (online) "%.2f В".format(d.batteryV) else "0,00 В",
            online && d.batteryV in 0.1f..12.1f,
            "13.6–14.4 В на заведённом авто",
            "Напряжение питания на клемме блока управления. Ниже 12.1 В — недозаряд генератора."
        ),
        SensorRowSpec(
            "Обороты (RPM)",
            if (online) "${d.rpm} об/м" else "0 об/м",
            online && d.rpm >= profile.redlineRpm,
            "ХХ: 650–750 об/мин",
            "Обороты коленвала по оптическому датчику CAS. Отсечка для ${profile.engine}: ${profile.redlineRpm.toInt()} об/мин."
        ),
        SensorRowSpec(
            "Скорость (VSS)",
            if (online) "${d.speedKmh} км/ч" + (if (d.speedIsGps) " (GPS)" else "") else "0 км/ч",
            false,
            "Приоритет: спутники GPS, резерв — спидометр",
            "Скорость берётся со спутников (точнее спидометра). При потере GPS автоматически переключается на датчик скорости автомобиля (VSS ЭБУ)."
        ),
        SensorRowSpec(
            "Наддув (Boost)",
            if (online && d.boostBar != null) "%+.2f бар".format(d.boostBar) else "—",
            online && (d.boostBar ?: 0f) > 1.35f,
            "Сток: 0.45–0.65 бар",
            "Избыточное давление наддува во впускном коллекторе."
        ),
        run {
            val mapKpa = d.boostBar?.let { (101.3f + it * 100f).coerceAtLeast(15f) }
            SensorRowSpec(
                "Абс. давление (MAP)",
                if (online && mapKpa != null) "%.0f кПа (%.2f бар)".format(mapKpa, mapKpa / 100f) else "—",
                online && (mapKpa ?: 0f) > 235f,
                "Зажигание: ~101 кПа • ХХ: 32–42 кПа",
                "Абсолютное давление во впускном коллекторе (Manifold Absolute Pressure). 101 кПа — атмосферное давление. Ниже 100 кПа — разрежение, выше 101 кПа — избыток наддува."
            )
        },

        SensorRowSpec(
            "Мощность / Момент",
            if (online) "${d.estHp} л.с. / ${d.estTorqueNm} Нм" else "0 л.с. / 0 Нм",
            false,
            "Расчёт по расходу воздуха MAF",
            "Текущая расчётная мощность и крутящий момент двигателя по массовому расходу воздуха и оборотам."
        )
    )

    val col2Items = listOf(
        SensorRowSpec(
            "MAF 1 (Вольтаж)",
            if (online) "%.3f В".format(d.maf1Volts) else "0,000 В",
            online && d.maf1Volts > 4.95f,
            "Зажигание: 0.35–0.45 В • ХХ: 1.00–1.20 В",
            "Сигнал расходомера воздуха. Упор в 5.0 В означает достижение предела пропускной способности MAF."
        ),
        SensorRowSpec(
            "Расход воздуха",
            if (online) "%.1f г/с".format(d.mafGs) else "0,0 г/с",
            false,
            "ХХ: 3.5–5.5 г/с",
            "Массовый расход воздуха через впускной тракт, пересчитанный под выбранный тип MAF."
        ),
        SensorRowSpec(
            "Дроссель (TPS)",
            if (online) "%.2f В (%.0f%%)".format(d.tpsVolts, d.tpsPct) else "0,00 В (0%)",
            online && (d.tpsVolts < 0.25f || d.tpsVolts > 4.75f),
            "Закрыт: 0.44–0.48 В • Полный газ: 4.1–4.3 В",
            "Датчик положения дроссельной заслонки. Неверная регулировка сбивает режим холостого хода."
        ),
        SensorRowSpec(
            "Нагрузка (TP)",
            if (online) "%.2f мс".format(d.loadTpMs) else "0,00 мс",
            false,
            "ХХ: 1.4–2.1 мс",
            "Теоретическая длительность впрыска (базовая нагрузка двигателя), определяющая ячейку топливной и зажигательной карт."
        ),
        SensorRowSpec(
            "Впрыск (Inj PW)",
            if (online) "%.2f мс".format(d.injPwMs) else "0,00 мс",
            false,
            "ХХ: 2.0–2.8 мс",
            "Фактическое время открытия топливных форсунок с учётом коррекций."
        ),
        SensorRowSpec(
            "Загрузка форсунок",
            if (online) "%.1f %%".format(d.injDutyPct) else "0,0 %",
            online && d.injDutyPct > 85f,
            "Безопасный предел до 85%",
            "Процент времени, в течение которого форсунки открыты за один цикл. Выше 85% форсунки работают на пределе."
        ),
        SensorRowSpec(
            "Угол зажигания",
            if (online) "%.1f °".format(d.timingDeg) else "0,0 °",
            online && d.knockActive,
            "ХХ: 15° (±2°) для RB25/RB26",
            "Текущий угол опережения зажигания (УОЗ). Резкое падение под нагрузкой говорит об откате по детонации."
        ),
        SensorRowSpec(
            "Лямбда-зонд (O2)",
            if (online) "%.2f В".format(d.o2Volts) else "0,00 В",
            online && d.o2FaultWarn,
            "Пульсация 0.10–0.90 В на ХХ и круизе",
            "Датчик кислорода в выхлопе. В закрытой петле напряжение должно быстро переключаться между бедной и богатой смесью."
        ),
        run {
            val ccPerMin = if (profile.engine.contains("26")) 444f else 370f
            val fuelGs = if (online && d.rpm > 0 && d.injPwMs > 0.5f) {
                (ccPerMin / 60f) * 0.74f * 6f * (d.injPwMs / 1000f) * (d.rpm / 120f)
            } else 0f
            val afrVal = if (fuelGs > 0.05f && d.mafGs > 0.2f) {
                (d.mafGs / fuelGs).coerceIn(9.5f, 19.5f)
            } else if (online) 14.7f else 0f

            val isLeanUnderLoad = online && d.loadTpMs > 6.5f && afrVal > 13.5f
            SensorRowSpec(
                "Смесь AFR (расч.)",
                if (online) "%.1f : 1".format(afrVal) else "0,0 : 1",
                isLeanUnderLoad,
                "ХХ и круиз: 14.7 • Буст: 11.2–12.2",
                "Расчётное соотношение воздух/топливо (Air-Fuel Ratio) по расходу воздуха MAF и времени впрыска форсунок ($ccPerMin cc). Бедная смесь под наддувом (> 13.5) опасна детонацией."
            )
        },


        SensorRowSpec(
            "Клапан ХХ (AAC)",
            if (online) "%.0f %%".format(d.aacPct) else "0 %",
            false,
            "Прогретый ХХ: 20–40%",
            "Скважность управляющего сигнала клапана добавочного воздуха (AAC Valve)."
        )
    )
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
// Верхняя полоса плашек «Сигналы и реле ЭБУ» как в Nissan Data Scan (Зелёный = работа, Красный = ошибка)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, panelBorderColor, RoundedCornerShape(10.dp))
                .padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ndsLamps.forEach { lamp ->
                NdsTopLampBadge(
                    lamp = lamp,
                    modifier = Modifier.weight(1f)
                ) {
                    selectedSensorInfo = SensorRowSpec(
                        label = lamp.fullTitle,
                        value = lamp.statusText,
                        warn = lamp.state == NdsFlagState.ERROR,
                        normInfo = lamp.normInfo,
                        detailInfo = lamp.detailInfo
                    )
                }
            }
        }
// Две просторные колонки датчиков ниже
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                Text(
                    "ТЕМПЕРАТУРЫ И ДВИЖЕНИЕ",
                    color = accentColor,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp
                )
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    col1Items.forEach { item ->
                        SensorInfoRow(item, accentColor) { selectedSensorInfo = item }
                    }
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
                Text(
                    "ВОЗДУХ, ТОПЛИВО И УОЗ",
                    color = accentColor,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp
                )
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    col2Items.forEach { item ->
                        SensorInfoRow(item, accentColor) { selectedSensorInfo = item }
                    }
                }
            }
        }
    }
}