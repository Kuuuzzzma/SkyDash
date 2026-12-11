package com.mynissan.skyline.screens.maps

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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

// Общая отрисовка матрицы 16x16 (топливная AFR или зажигательная УОЗ) с подсветкой активной ячейки.
// @param cellText функция, возвращающая текст ячейки по (rowIdx, colIdx) с форматом строки.
// @param activeRpmIdx индекс текущей строки по оборотам двигателя.
// @param activeTpIdx индекс текущего столбца по нагрузке Load TP.
// @param rightInfo строка справа в шапке (текущие параметры).
// @param bottomHint пояснение активной режимной точки внизу.
// @param modifier внешний модификатор (например, Modifier.weight(1f) из родительской колонки).
@Composable
fun MapsMatrixTab(
    modifier: Modifier = Modifier,
    accentColor: Color,
    panelBorderColor: Color,
    romStatusText: String,
    rightInfo: String,
    activeRpmIdx: Int,
    activeTpIdx: Int,
    cellText: (Int, Int) -> String,
    bottomHint: String
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF161B26))
            .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        // Верхняя строка статуса источника ROM и текущих параметров
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = romStatusText,
                color = Color(0xFF94A3B8),
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = rightInfo,
                color = accentColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }

        // Шапка оси Load TP (16 столбцов)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "RPM \\ TP",
                color = accentColor,
                fontSize = 9.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.width(42.dp),
                textAlign = TextAlign.Center
            )
            MAP_TP_AXIS.forEachIndexed { cIdx, tpVal ->
                val isColActive = cIdx == activeTpIdx
                Text(
                    text = "%.1f".format(Locale.US, tpVal),
                    color = if (isColActive) accentColor else Color(0xFF94A3B8),
                    fontSize = 9.sp,
                    fontWeight = if (isColActive) FontWeight.Black else FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 16 строк по RPM
        MAP_RPM_AXIS.forEachIndexed { rIdx, rpmVal ->
            val isRowActive = rIdx == activeRpmIdx
            Row(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$rpmVal",
                    color = if (isRowActive) accentColor else Color(0xFF94A3B8),
                    fontSize = 9.sp,
                    fontWeight = if (isRowActive) FontWeight.Black else FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(42.dp)
                )

                for (cIdx in 0 until 16) {
                    val isCellActive = rIdx == activeRpmIdx && cIdx == activeTpIdx
                    val isBoostZone = cIdx >= 11
                    val text = cellText(rIdx, cIdx)

                    val cellBg = when {
                        isCellActive -> accentColor
                        isBoostZone -> Color(0xFF231822)
                        else -> Color(0xFF132229)
                    }
                    val textCol = when {
                        isCellActive -> Color(0xFF060911)
                        isBoostZone -> Color(0xFFFCA5A5)
                        else -> Color(0xFFCBD5E1)
                    }

                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(3.dp))
                            .background(cellBg)
                            .then(if (isCellActive) Modifier.border(1.dp, Color.White, RoundedCornerShape(3.dp)) else Modifier),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = text,
                            color = textCol,
                            fontSize = 9.sp,
                            fontWeight = if (isCellActive) FontWeight.Black else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
        // Нижняя строка пояснения активной режимной точки и легенды
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = bottomHint,
                color = Color(0xFF94A3B8),
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text("■ Крейсер", color = Color(0xFF4ADE80), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            Text("■ Буст", color = Color(0xFFEF4444), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
    }
}

// Контурная кнопка верхней панели вкладки «Карты».
@Composable
fun MapsTopTabBtn(
    text: String,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) accent.copy(alpha = 0.16f) else Color(0xFF0F172A))
            .border(if (active) 1.5.dp else 1.dp, if (active) accent else Color(0xFF334155), RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (active) Color.White else Color(0xFFCBD5E1),
            fontSize = 10.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

