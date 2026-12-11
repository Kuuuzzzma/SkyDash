package com.mynissan.skyline

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynissan.skyline.screens.fuel.FuelConsumptionChartTab
import com.mynissan.skyline.screens.fuel.FuelRefuelCounterTab
import com.mynissan.skyline.screens.fuel.FuelTripCostTab
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

internal data class FuelTracePoint(
    val l100: Float,
    val injMs: Float
)

internal data class RefuelRecord(
    val id: String,
    val dateLabel: String,
    val grade: String,
    val liters: Float,
    val pricePerLiter: Float
) {
    val totalRub: Float get() = liters * pricePerLiter
}

internal object FuelTripPrefs {
    fun getFuelGrade(ctx: Context): String =
        ctx.getSharedPreferences("nismo_fuel_prefs", Context.MODE_PRIVATE).getString("fuel_grade", "АИ-98") ?: "АИ-98"

    fun setFuelGrade(ctx: Context, grade: String) {
        ctx.getSharedPreferences("nismo_fuel_prefs", Context.MODE_PRIVATE).edit()
            .putString("fuel_grade", grade).apply()
    }

    fun getPriceStr(ctx: Context): String =
        ctx.getSharedPreferences("nismo_fuel_prefs", Context.MODE_PRIVATE).getString("price_str", "78.50") ?: "78.50"

    fun setPriceStr(ctx: Context, price: String) {
        ctx.getSharedPreferences("nismo_fuel_prefs", Context.MODE_PRIVATE).edit()
            .putString("price_str", price).apply()
    }

    fun getTotalDist(ctx: Context): Float =
        ctx.getSharedPreferences("nismo_fuel_prefs", Context.MODE_PRIVATE).getFloat("total_dist", 0f)

    fun getTotalFuel(ctx: Context): Float =
        ctx.getSharedPreferences("nismo_fuel_prefs", Context.MODE_PRIVATE).getFloat("total_fuel", 0f)

    fun addTotals(ctx: Context, dDist: Float, dFuel: Float) {
        if (dDist <= 0f && dFuel <= 0f) return
        val prefs = ctx.getSharedPreferences("nismo_fuel_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putFloat("total_dist", prefs.getFloat("total_dist", 0f) + dDist.coerceAtLeast(0f))
            .putFloat("total_fuel", prefs.getFloat("total_fuel", 0f) + dFuel.coerceAtLeast(0f))
            .apply()
    }

    fun resetTotals(ctx: Context) {
        ctx.getSharedPreferences("nismo_fuel_prefs", Context.MODE_PRIVATE).edit()
            .putFloat("total_dist", 0f)
            .putFloat("total_fuel", 0f)
            .apply()
    }

    fun loadRefuels(ctx: Context): List<RefuelRecord> {
        val raw = ctx.getSharedPreferences("nismo_fuel_prefs", Context.MODE_PRIVATE)
            .getString("refuel_history", "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(";").mapNotNull { token ->
            val p = token.split("|")
            if (p.size < 5) return@mapNotNull null
            val lit = p[3].toFloatOrNull() ?: return@mapNotNull null
            val prc = p[4].toFloatOrNull() ?: return@mapNotNull null
            RefuelRecord(p[0], p[1], p[2], lit, prc)
        }
    }

    fun saveRefuels(ctx: Context, list: List<RefuelRecord>) {
        val serialized = list.joinToString(";") { "${it.id}|${it.dateLabel}|${it.grade}|${it.liters}|${it.pricePerLiter}" }
        ctx.getSharedPreferences("nismo_fuel_prefs", Context.MODE_PRIVATE).edit()
            .putString("refuel_history", serialized)
            .apply()
    }
}

@Composable
internal fun FuelTabBtn(
    text: String,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val activeCol = if (danger) Color(0xFFEF4444) else accent
    val borderCol = when {
        active -> activeCol
        danger -> Color(0xFF7F1D1D)
        else -> Color(0xFF334155)
    }
    val textCol = when {
        active -> Color.White
        danger -> Color(0xFFFCA5A5)
        else -> Color(0xFFCBD5E1)
    }
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) activeCol.copy(alpha = 0.16f) else Color(0xFF0F172A))
            .border(if (active) 1.5.dp else 1.dp, borderCol, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textCol,
            fontSize = 10.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
@Composable
fun FuelTripScreen(d: RbTelemetry) {
    val ctx = LocalContext.current
    val accentColor = rememberAppAccentColor()
    val panelBorderColor = rememberAppBorderColor()
    val online = d.connected || d.demoMode

    // 0 = Поездка и стоимость, 1 = Счётчик заправок (график вынесен в левую панель)
    var subTab by remember { mutableIntStateOf(0) }
    var fuelGrade by remember { mutableStateOf(FuelTripPrefs.getFuelGrade(ctx)) }
    var priceInput by remember { mutableStateOf(FuelTripPrefs.getPriceStr(ctx)) }

    val pricePerLiter = remember(priceInput) {
        priceInput.replace(',', '.').toFloatOrNull()?.coerceIn(0f, 500f) ?: 0f
    }

    var distOffset by remember { mutableFloatStateOf(0f) }
    var fuelOffset by remember { mutableFloatStateOf(0f) }
    var lastRawDist by remember { mutableFloatStateOf(d.tripDistKm) }
    var lastRawFuel by remember { mutableFloatStateOf(d.tripFuelL) }

    var savedTotalDist by remember { mutableFloatStateOf(FuelTripPrefs.getTotalDist(ctx)) }
    var savedTotalFuel by remember { mutableFloatStateOf(FuelTripPrefs.getTotalFuel(ctx)) }
    var traceList by remember { mutableStateOf(emptyList<FuelTracePoint>()) }

    // Состояние журнала заправок
    var refuels by remember { mutableStateOf(FuelTripPrefs.loadRefuels(ctx)) }
    var addLitersInput by remember { mutableStateOf("40") }
    var addPriceInput by remember { mutableStateOf(priceInput) }

    LaunchedEffect(d.tripDistKm, d.tripFuelL, d.injPwMs, d.speedKmh, online) {
        if (!online) return@LaunchedEffect
        val deltaD = (d.tripDistKm - lastRawDist).coerceAtLeast(0f)
        val deltaF = (d.tripFuelL - lastRawFuel).coerceAtLeast(0f)
        lastRawDist = d.tripDistKm
        lastRawFuel = d.tripFuelL
        if (deltaD > 0f || deltaF > 0f) {
            FuelTripPrefs.addTotals(ctx, deltaD, deltaF)
            savedTotalDist = FuelTripPrefs.getTotalDist(ctx)
            savedTotalFuel = FuelTripPrefs.getTotalFuel(ctx)
        }

        val currentL100 = when {
            d.instL100 != null -> d.instL100
            d.speedKmh >= 5 && d.instLh > 0f -> (d.instLh / d.speedKmh) * 100f
            d.speedKmh >= 5 -> ((d.injPwMs * d.rpm * 0.012f) / d.speedKmh) * 100f
            else -> 0f
        }.coerceIn(0f, 35f)

        traceList = (traceList + FuelTracePoint(l100 = currentL100, injMs = d.injPwMs)).takeLast(90)
    }

    val tripDist = (d.tripDistKm - distOffset).coerceAtLeast(0f)
    val tripFuel = (d.tripFuelL - fuelOffset).coerceAtLeast(0f)
    // Цена берётся из последней добавленной заправки; сохранённая цена — запасной вариант.
    val effectivePricePerLiter = refuels.firstOrNull()?.pricePerLiter?.takeIf { it > 0f } ?: pricePerLiter
    val tripCostRub = tripFuel * effectivePricePerLiter
    val avgL100 = if (tripDist > 0.05f && tripFuel > 0.001f) {
        (tripFuel / tripDist) * 100f
    } else if (online && d.tripAvgL100 > 0f) {
        d.tripAvgL100
    } else {
        13.5f
    }
    val costPerKm = (avgL100 / 100f) * effectivePricePerLiter

    val instL100Str = when {
        !online -> "—"
        d.speedKmh < 5 -> "Холостой ход"
        else -> "%.1f л / 100 км".format(traceList.lastOrNull()?.l100 ?: d.instL100 ?: 0f)
    }
    val instLhStr = if (online) "%.2f л / час".format(if (d.instLh > 0f) d.instLh else d.injPwMs * d.rpm * 0.00045f) else "—"
    val avgLeftStr = if (online) "%.1f л / 100 км".format(avgL100) else "—"

    val totalRefuelLiters = remember(refuels) { refuels.sumOf { it.liters.toDouble() }.toFloat() }
    val totalRefuelRub = remember(refuels) { refuels.sumOf { it.totalRub.toDouble() }.toFloat() }

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Левая панель: мгновенный и средний расход, живой график и сброс текущей поездки
        Column(
            Modifier
                .width(250.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    "РАСХОД И ТОПЛИВО",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp
                )

                SensorTile("НА 100 КМ", instL100Str, false)
                SensorTile("В ЧАС", instLhStr, false)
                SensorTile("СРЕДНИЙ РАСХОД", avgLeftStr, avgL100 > 20f)

            }

            FuelConsumptionChartTab(
                traceList = traceList,
                accentColor = accentColor,
                onClearTrace = { traceList = emptyList() },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .heightIn(min = 110.dp)
            )

            FuelTabBtn(
                text = "СБРОСИТЬ ТЕКУЩУЮ ПОЕЗДКУ",
                active = false,
                accent = accentColor,
                danger = true,
                modifier = Modifier.fillMaxWidth()
            ) {
                distOffset = d.tripDistKm
                fuelOffset = d.tripFuelL
            }
        }

        // Правая панель: 2 подвкладки ("Поездка и стоимость", "Счётчик заправок")
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                FuelTabBtn("ПОЕЗДКА И СТОИМОСТЬ", subTab == 0, accentColor, Modifier.weight(1f)) { subTab = 0 }
                FuelTabBtn("СЧЁТЧИК ЗАПРАВОК (${refuels.size})", subTab == 1, accentColor, Modifier.weight(1f)) { subTab = 1 }
            }

            when (subTab) {
                0 -> {
                    FuelTripCostTab(
                        online = online,
                        tripDist = tripDist,
                        fuelGrade = fuelGrade,
                        tripFuel = tripFuel,
                        tripCostRub = tripCostRub,
                        costPerKm = costPerKm,
                        savedTotalDist = savedTotalDist,
                        savedTotalFuel = savedTotalFuel,
                        pricePerLiter = effectivePricePerLiter,
                        accentColor = accentColor,
                        onResetTotals = {
                            FuelTripPrefs.resetTotals(ctx)
                            savedTotalDist = 0f
                            savedTotalFuel = 0f
                        }
                    )
                }
                else -> {
                    FuelRefuelCounterTab(
                        ctx = ctx,
                        refuels = refuels,
                        onRefuelsChange = { refuels = it },
                        addLitersInput = addLitersInput,
                        onAddLitersInputChange = { addLitersInput = it },
                        addPriceInput = addPriceInput,
                        onAddPriceInputChange = { addPriceInput = it },
                        fuelGrade = fuelGrade,
                        onFuelGradeChange = { grade ->
                            fuelGrade = grade
                            FuelTripPrefs.setFuelGrade(ctx, grade)
                        },
                        accentColor = accentColor,
                        totalRefuelLiters = totalRefuelLiters,
                        totalRefuelRub = totalRefuelRub
                    )
                }
            }
        }
    }
}