package com.mynissan.skyline.screens.fuel

import android.content.Context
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynissan.skyline.FuelTabBtn
import com.mynissan.skyline.FuelTripPrefs
import com.mynissan.skyline.RefuelRecord
import com.mynissan.skyline.SensorTile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
internal fun ColumnScope.FuelRefuelCounterTab(
    ctx: Context,
    refuels: List<RefuelRecord>,
    onRefuelsChange: (List<RefuelRecord>) -> Unit,
    addLitersInput: String,
    onAddLitersInputChange: (String) -> Unit,
    addPriceInput: String,
    onAddPriceInputChange: (String) -> Unit,
    fuelGrade: String,
    onFuelGradeChange: (String) -> Unit,
    accentColor: Color,
    totalRefuelLiters: Float,
    totalRefuelRub: Float
) {
    // Подвкладка 2: марка бензина, счётчик и журнал заправок
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Марка бензина (перенесена из левой панели)
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Марка бензина:", color = Color(0xFF94A3B8), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("АИ-92", "АИ-95", "АИ-98", "АИ-100").forEach { grade ->
                    FuelTabBtn(
                        text = grade,
                        active = fuelGrade == grade,
                        accent = accentColor,
                        modifier = Modifier.weight(1f)
                    ) {
                        onFuelGradeChange(grade)
                    }
                }
            }
        }

        // Панель добавления новой заправки (литры + цена за литр)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF0F172A))
                .border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Литров:", color = Color(0xFFCBD5E1), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            Box(
                Modifier
                    .width(56.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF060911))
                    .border(1.dp, accentColor, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                BasicTextField(
                    value = addLitersInput,
                    onValueChange = { raw ->
                        onAddLitersInputChange(raw.filter { it.isDigit() || it == '.' || it == ',' }.take(5))
                    },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Black),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    cursorBrush = SolidColor(accentColor),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text("Цена ₽/л:", color = Color(0xFFCBD5E1), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            Box(
                Modifier
                    .width(62.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF060911))
                    .border(1.dp, accentColor, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                BasicTextField(
                    value = addPriceInput,
                    onValueChange = { raw ->
                        onAddPriceInputChange(raw.filter { it.isDigit() || it == '.' || it == ',' }.take(6))
                    },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Black),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    cursorBrush = SolidColor(accentColor),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            FuelTabBtn(
                text = "+ ДОБАВИТЬ ЗАПРАВКУ",
                active = true,
                accent = accentColor,
                modifier = Modifier.weight(1f)
            ) {
                val lit = addLitersInput.replace(',', '.').toFloatOrNull() ?: 0f
                val prc = addPriceInput.replace(',', '.').toFloatOrNull() ?: 0f
                if (lit > 0f && prc > 0f) {
                    val stamp = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date())
                    val rec = RefuelRecord(
                        id = UUID.randomUUID().toString().take(8),
                        dateLabel = stamp,
                        grade = fuelGrade,
                        liters = lit,
                        pricePerLiter = prc
                    )
                    val updated = listOf(rec) + refuels
                    onRefuelsChange(updated)
                    FuelTripPrefs.saveRefuels(ctx, updated)
                    FuelTripPrefs.setPriceStr(ctx, prc.toString())
                }
            }
        }

        // Сводка по всем заправкам (плитки друг под другом)
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            SensorTile("ВСЕГО ЗАПРАВОК", "${refuels.size} шт.", false)
            SensorTile("ЗАПРАВЛЕНО ЛИТРОВ", "%.1f литров".format(totalRefuelLiters), false)
            SensorTile("ОБЩАЯ СУММА ЗАПРАВОК", "%.0f рублей".format(totalRefuelRub), false)
        }

        // Список добавленных заправок
        if (refuels.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "Записей о заправках пока нет — укажите литры и цену выше и нажмите «+ Добавить заправку»",
                    color = Color(0xFF64748B),
                    fontSize = 11.sp
                )
            }
        } else {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                refuels.forEach { item ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0F172A))
                            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(item.dateLabel, color = Color(0xFF94A3B8), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        Text(item.grade, color = accentColor, fontSize = 11.sp, fontWeight = FontWeight.Black)
                        Text("%.1f литров × %.2f ₽".format(item.liters, item.pricePerLiter), color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Text("%.0f рублей".format(item.totalRub), color = Color(0xFF4ADE80), fontSize = 11.sp, fontWeight = FontWeight.Black)
                        Text(
                            "×",
                            color = Color(0xFFFCA5A5),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable {
                                    val updated = refuels.filterNot { it.id == item.id }
                                    onRefuelsChange(updated)
                                    FuelTripPrefs.saveRefuels(ctx, updated)
                                }
                                .padding(horizontal = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
