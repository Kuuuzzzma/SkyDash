package com.mynissan.skyline.screens.maps

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.mynissan.skyline.RbTelemetry

// Подвкладка «Карта зажигания (УОЗ)»: матрица углов зажигания 16x16.
@Composable
fun ColumnScope.MapsIgnTab(
    d: RbTelemetry,
    online: Boolean,
    accentColor: Color,
    panelBorderColor: Color,
    romStatusText: String,
    activeRpmIdx: Int,
    activeTpIdx: Int,
    table: Array<IntArray>
) {
    val rightInfo = "Сейчас: ${if (online) d.rpm else 0} об/м • Load %.1f мс • УОЗ %.1f°".format(
        if (online) d.loadTpMs else 0f,
        if (online) d.timingDeg else 0f
    )
    val curRpm = MAP_RPM_AXIS[activeRpmIdx]
    val curTp = MAP_TP_AXIS[activeTpIdx]
    val ignVal = table[activeRpmIdx][activeTpIdx]
    val hint = "Режим: $curRpm об/мин, Load/TP %.1f мс → Угол зажигания: $ignVal° до ВМТ (под нагрузкой ЭБУ делает угол позже)".format(
        curTp
    )

    MapsMatrixTab(
        modifier = Modifier.weight(1f),
        accentColor = accentColor,
        panelBorderColor = panelBorderColor,
        romStatusText = romStatusText,
        rightInfo = rightInfo,
        activeRpmIdx = activeRpmIdx,
        activeTpIdx = activeTpIdx,
        cellText = { r, c -> "${table[r][c]}" },
        bottomHint = hint
    )
}
