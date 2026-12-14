package com.mynissan.skyline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun NismoButton(text: String, bg: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
fun SensorTile(label: String, value: String, warn: Boolean, emphasize: Boolean = true) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (warn) Color(0xFF450A0A) else Color(0xFF161B26))
            .border(1.dp, if (warn) Color(0xFFEF4444) else rememberAppBorderColor(), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = Color(0xFF94A3B8),
            fontSize = 11.sp,
            fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            value,
            color = if (warn) Color(0xFFFCA5A5) else Color.White,
            fontSize = 13.sp,
            fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
fun NismoDial(
    title: String,
    subtitle: String,
    value: Float,
    maxValue: Float,
    majorStep: Float,
    redlineStart: Float,
    labelDivisor: Float,
    digitalText: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF11141C))
            .border(1.dp, rememberAppBorderColor(), RoundedCornerShape(16.dp))
            .padding(6.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = minOf(size.width, size.height) * 0.46f
            val center = Offset(size.width / 2f, size.height / 2f)

            drawCircle(Color(0xFF475569), radius = radius + 6f, center = center)
            drawCircle(Color(0xFFF8FAFC), radius = radius, center = center)
            drawCircle(Color(0xFFE2E8F0), radius = radius * 0.92f, center = center, style = Stroke(2f))

            val startAngle = 135f
            val sweepTotal = 270f

            val redFraction = ((maxValue - redlineStart) / maxValue).coerceIn(0f, 1f)
            val redSweep = sweepTotal * redFraction
            drawArc(
                color = Color(0xFFDC2626),
                startAngle = startAngle + sweepTotal - redSweep,
                sweepAngle = redSweep,
                useCenter = false,
                topLeft = Offset(center.x - radius * 0.86f, center.y - radius * 0.86f),
                size = Size(radius * 1.72f, radius * 1.72f),
                style = Stroke(width = 14f)
            )

            val steps = (maxValue / (majorStep / 2f)).toInt()
            val paint = android.graphics.Paint().apply {
                textAlign = android.graphics.Paint.Align.CENTER
                textSize = radius * 0.145f
                isFakeBoldText = true
                isAntiAlias = true
            }

            for (i in 0..steps) {
                val curVal = i * (majorStep / 2f)
                val frac = curVal / maxValue
                val angleDeg = startAngle + frac * sweepTotal
                val rad = Math.toRadians(angleDeg.toDouble())
                val isMajor = i % 2 == 0
                val isRed = curVal >= redlineStart

                val innerR = radius * (if (isMajor) 0.76f else 0.83f)
                val outerR = radius * 0.91f
                drawLine(
                    color = if (isRed) Color(0xFFDC2626) else Color(0xFF0F172A),
                    start = Offset(center.x + innerR * cos(rad).toFloat(), center.y + innerR * sin(rad).toFloat()),
                    end = Offset(center.x + outerR * cos(rad).toFloat(), center.y + outerR * sin(rad).toFloat()),
                    strokeWidth = if (isMajor) 4.5f else 2.2f
                )

                if (isMajor) {
                    val textR = radius * 0.61f
                    val tx = center.x + textR * cos(rad).toFloat()
                    val ty = center.y + textR * sin(rad).toFloat() + paint.textSize * 0.35f
                    paint.color = if (isRed) android.graphics.Color.rgb(220, 38, 38) else android.graphics.Color.rgb(15, 23, 42)
                    val numVal = if (labelDivisor > 1f) (curVal / labelDivisor).toInt() else curVal.toInt()
                    drawContext.canvas.nativeCanvas.drawText(numVal.toString(), tx, ty, paint)
                }
            }

            paint.color = android.graphics.Color.rgb(225, 29, 72)
            paint.textSize = radius * 0.13f
            drawContext.canvas.nativeCanvas.drawText(title, center.x, center.y - radius * 0.22f, paint)

            paint.color = android.graphics.Color.rgb(71, 85, 105)
            paint.textSize = radius * 0.10f
            drawContext.canvas.nativeCanvas.drawText(subtitle, center.x, center.y + radius * 0.32f, paint)

            val clamped = value.coerceIn(0f, maxValue)
            val needleAngle = startAngle + (clamped / maxValue) * sweepTotal
            val nRad = Math.toRadians(needleAngle.toDouble())
            val tip = Offset(center.x + radius * 0.84f * cos(nRad).toFloat(), center.y + radius * 0.84f * sin(nRad).toFloat())
            val tail = Offset(center.x - radius * 0.18f * cos(nRad).toFloat(), center.y - radius * 0.18f * sin(nRad).toFloat())

            drawLine(Color(0xFFEF4444), tail, tip, strokeWidth = 7f, cap = StrokeCap.Round)
            drawCircle(Color(0xFF0F172A), radius = radius * 0.11f, center = center)
            drawCircle(Color(0xFFEF4444), radius = radius * 0.045f, center = center)
        }

        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF0F172A))
                .border(1.dp, Color(0xFF334155), RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = 2.dp)
        ) {
            Text(digitalText, color = Color(0xFFFBBF24), fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
        }
    }
}

// ---------------- Стартовое меню выбора автомобиля ----------------
// Группы: Skyline, Laurel, Silvia, Cedric, Gloria (и родственная Stagea).
// Нажатие на группу открывает список моделей группы; у каждой модели —
// свои штатные моторы и коробки (со свапами в стартовом списке моторов).
@Composable
fun WelcomeSetupScreen(initial: CarProfile) {
    val ctx = LocalContext.current
    val accent = rememberAppAccentColor()
    val borderColor = rememberAppBorderColor()

    var selGroup by remember { mutableStateOf(CarProfileStore.groups().first()) }
    var selModel by remember { mutableStateOf(initial.modelName.ifBlank { "" }) }
    var selChassis by remember { mutableStateOf(initial.chassis) }
    var year by remember { mutableIntStateOf(initial.year) }
    var selEngine by remember { mutableStateOf(initial.engine) }
    var selGearbox by remember { mutableStateOf(initial.gearbox) }
    var hasOilCooler by remember { mutableStateOf(initial.hasOilCooler) }

    val spec = CarProfileStore.specFor(selModel)
    val enginesList = spec?.engines ?: CarProfileStore.carCatalog.map { it.engines }.flatten().distinct()
    val gearboxesList = spec?.gearboxes ?: listOf("МКПП (5/6-ст)", "АКПП (RE4R01A / RE4R03A)")

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0A0C12), Color(0xFF131722))))
            .padding(14.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("SKYDASH", color = accent, fontWeight = FontWeight.Black, fontSize = 22.sp, letterSpacing = 2.sp, maxLines = 1, softWrap = false)
            Spacer(Modifier.width(10.dp))
            Text(
                "ПРОФИЛЬ АВТОМОБИЛЯ",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            NismoButton("СОХРАНИТЬ И ЗАПУСТИТЬ →", accent) {
                val finalEngine = if (enginesList.contains(selEngine)) selEngine else enginesList.firstOrNull() ?: selEngine
                val finalGearbox = if (gearboxesList.contains(selGearbox)) selGearbox else gearboxesList.firstOrNull() ?: selGearbox
                CarProfileStore.save(
                    ctx,
                    CarProfile(
                        configured = true,
                        chassis = selChassis,
                        modelGroup = selGroup,
                        modelName = selModel,
                        year = year,
                        engine = finalEngine,
                        gearbox = finalGearbox,
                        hasOilCooler = hasOilCooler
                    )
                )
            }
        }

        // 1. Группа моделей
        SetupSection("1. МАРКА / СЕРИЯ (НАЖМИТЕ ДЛЯ ВЫБОРА МОДЕЛИ)") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CarProfileStore.groups().forEach { g ->
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selGroup == g) accent else Color(0xFF0F172A))
                            .border(1.dp, if (selGroup == g) accent else Color(0xFF334155), RoundedCornerShape(8.dp))
                            .clickable {
                                selGroup = g
                                val first = CarProfileStore.modelsOf(g).firstOrNull()
                                if (first != null && CarProfileStore.modelsOf(g).none { it.model == selModel }) {
                                    selModel = first.model
                                    selChassis = first.chassis
                                    selEngine = first.engines.first()
                                    selGearbox = first.gearboxes.first()
                                    year = first.yearTo
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(g, color = Color.White, fontWeight = if (selGroup == g) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // 2. Модели выбранной группы
        SetupSection("2. МОДЕЛЬ (${selGroup.uppercase()})") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CarProfileStore.modelsOf(selGroup).forEach { m ->
                    val selected = selModel == m.model
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) accent.copy(alpha = 0.25f) else Color(0xFF0F172A))
                            .border(1.dp, if (selected) accent else Color(0xFF334155), RoundedCornerShape(8.dp))
                            .clickable {
                                selModel = m.model
                                selChassis = m.chassis
                                selEngine = m.engines.first()
                                selGearbox = m.gearboxes.first()
                                year = m.yearTo
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(m.model, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, softWrap = false)
                                Text(
                                    "${m.chassis} • ${m.yearFrom}–${m.yearTo} • ${m.engines.size} моторов",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            if (selected) {
                                Text("✓", color = accent, fontSize = 16.sp, fontWeight = FontWeight.Black)
                            }
                        }
                    }
                }
            }
        }

        // 3. Год выпуска
        SetupSection("3. ГОД ВЫПУСКА") {
            val yearsRange = spec?.let { (it.yearFrom..it.yearTo).toList() } ?: (1989..2026).toList()
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(yearsRange) { y ->
                    SetupChip(y.toString(), year == y) { year = y }
                }
            }
        }

        // 4. Мотор (штатные для модели)
        SetupSection("4. ДВИГАТЕЛЬ (ШТАТНЫЕ ДЛЯ МОДЕЛИ)") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                enginesList.forEach { eng ->
                    SetupChip(eng, selEngine == eng) { selEngine = eng }
                }
            }
        }

        // 5. Коробка (штатные для модели)
        SetupSection("5. КОРОБКА ПЕРЕДАЧ") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                gearboxesList.forEach { gb ->
                    SetupChip(gb, selGearbox == gb) { selGearbox = gb }
                }
            }
        }

        // 6. Маслокулер
        SetupSection("6. ОХЛАЖДЕНИЕ МАСЛА") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Внешний маслокулер:", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Switch(
                    checked = hasOilCooler,
                    onCheckedChange = { hasOilCooler = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = accent)
                )
            }
        }
    }
}

@Composable
private fun SetupSection(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF161B26))
            .border(1.dp, rememberAppBorderColor(), RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, color = Color(0xFF94A3B8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun SetupChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val accent = rememberAppAccentColor()
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accent else Color(0xFF0F172A))
            .border(1.dp, if (selected) accent else Color(0xFF334155), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(text, color = Color.White, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}
