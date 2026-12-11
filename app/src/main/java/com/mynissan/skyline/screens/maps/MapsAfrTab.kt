package com.mynissan.skyline.screens.maps

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.mynissan.skyline.RbTelemetry

// Подвкладка «Топливная карта (AFR)»: матрица целевой смеси 16x16.
@Composable
fun ColumnScope.MapsAfrTab(
    d: RbTelemetry,
    online: Boolean,
    accentColor: Color,
    panelBorderColor: Color,
    romStatusText: String,
    activeRpmIdx: Int,
    activeTpIdx: Int,
    table: Array<FloatArray>
) {
    val rightInfo = "Сейчас: ${if (online) d.rpm else 0} об/м • Load %.1f мс • Впрыск %.2f мс".format(
        if (online) d.loadTpMs else 0f,
        if (online) d.injPwMs else 0f
    )
    val curRpm = MAP_RPM_AXIS[activeRpmIdx]
    val curTp = MAP_TP_AXIS[activeTpIdx]
    val afrVal = table[activeRpmIdx][activeTpIdx]
    val hint = "Режим: $curRpm об/мин, Load/TP %.1f мс → Целевая смесь: %.1f AFR (чем меньше число, тем богаче топливо)".format(
        curTp,
        afrVal
    )

    MapsMatrixTab(
        modifier = Modifier.weight(1f),
        accentColor = accentColor,
        panelBorderColor = panelBorderColor,
        romStatusText = romStatusText,
        rightInfo = rightInfo,
        activeRpmIdx = activeRpmIdx,
        activeTpIdx = activeTpIdx,
        cellText = { r, c -> "%.1f".format(table[r][c]) },
        bottomHint = hint
    )
}
