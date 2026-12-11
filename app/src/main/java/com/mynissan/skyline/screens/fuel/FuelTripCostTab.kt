package com.mynissan.skyline.screens.fuel

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynissan.skyline.FuelTabBtn
import com.mynissan.skyline.SensorTile

@Composable
internal fun ColumnScope.FuelTripCostTab(
    online: Boolean,
    tripDist: Float,
    fuelGrade: String,
    tripFuel: Float,
    tripCostRub: Float,
    costPerKm: Float,
    savedTotalDist: Float,
    savedTotalFuel: Float,
    pricePerLiter: Float,
    accentColor: Color,
    onResetTotals: () -> Unit
) {
    // Поездка и накопительный итог сверху, стоимость текущей поездки - в самом низу.
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        SensorTile(
            label = "ПРОЙДЕННОЕ РАССТОЯНИЕ",
            value = if (online) "%.2f километров".format(tripDist) else "—",
            warn = false
        )
        SensorTile(
            label = "ИЗРАСХОДОВАНО ТОПЛИВА ($fuelGrade)",
            value = if (online) "%.2f литров".format(tripFuel) else "—",
            warn = false
        )

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF0F172A))
                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text("ОБЩИЙ НАКОПИТЕЛЬНЫЙ ИТОГ (СОХРАНЯЕТСЯ В ПАМЯТИ)", color = Color(0xFF94A3B8), fontSize = 10.sp, fontWeight = FontWeight.Black, maxLines = 1, softWrap = false)
                Text(
                    "Пробег: %.1f километров • Топливо: %.1f литров • Сумма: %.0f рублей".format(
                        savedTotalDist,
                        savedTotalFuel,
                        savedTotalFuel * pricePerLiter
                    ),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
            FuelTabBtn("ОБНУЛИТЬ ИТОГ", false, accentColor, danger = true) {
                onResetTotals()
            }
        }

        Spacer(Modifier.weight(1f))

        // Низ: стоимость текущей поездки.
        SensorTile(
            label = "СТОИМОСТЬ ТЕКУЩЕЙ ПОЕЗДКИ",
            value = if (online) "%.0f рублей (%.2f ₽ за километр)".format(tripCostRub, costPerKm) else "—",
            warn = false
        )
    }
}
