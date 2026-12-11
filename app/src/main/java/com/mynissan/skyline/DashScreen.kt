package com.mynissan.skyline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.hypot
import kotlin.math.roundToInt

// Стандартный набор центральных плашек: по высоте он ровно совпадает с тахометром и спидометром.
private val STANDARD_TILE_IDS = listOf("std_water", "std_oil", "std_egt", "std_atf", "std_volt")
private val STANDARD_TILE_Y = listOf(0.05f, 0.235f, 0.42f, 0.605f, 0.79f)

// Вычисляет размер виджета в пикселях пропорционально реальному экрану смартфона или магнитолы
private fun widgetSizePx(w: DashWidgetConfig, totalW: Float, totalH: Float): Pair<Float, Float> {
    val baseW = when {
        w.isPrimary -> minOf(totalH * 0.91f, totalW * 0.34f)
        w.style == DashWidgetStyle.DIAL -> minOf(totalH * 0.44f, totalW * 0.18f)
        else -> totalW * 0.22f
    }
    val baseH = when {
        w.isPrimary -> minOf(totalH * 0.91f, totalW * 0.34f)
        w.style == DashWidgetStyle.DIAL -> minOf(totalH * 0.44f, totalW * 0.18f)
        else -> totalH * 0.145f
    }
    return (baseW * w.scale) to (baseH * w.scale)
}

private fun hasCollision(
    candidateRect: Rect,
    selfId: String,
    allWidgets: List<DashWidgetConfig>,
    totalW: Float,
    totalH: Float
): Boolean {
    val pad = 4f
    val c = Rect(candidateRect.left + pad, candidateRect.top + pad, candidateRect.right - pad, candidateRect.bottom - pad)
    for (other in allWidgets) {
        if (other.id == selfId) continue
        val (ow, oh) = widgetSizePx(other, totalW, totalH)
        val ox = other.xNorm * totalW
        val oy = other.yNorm * totalH
        val oRect = Rect(ox, oy, ox + ow, oy + oh)
        if (c.overlaps(oRect)) return true
    }
    return false
}

private fun findNearestFreeSlot(
    targetX: Float,
    targetY: Float,
    widget: DashWidgetConfig,
    allWidgets: List<DashWidgetConfig>,
    totalW: Float,
    totalH: Float,
    cellW: Float,
    cellH: Float,
    gridCols: Int,
    gridRows: Int
): Pair<Float, Float>? {
    val (wPx, hPx) = widgetSizePx(widget, totalW, totalH)
    val maxX = (totalW - wPx).coerceAtLeast(0f)
    val maxY = (totalH - hPx).coerceAtLeast(0f)

    var bestPos: Pair<Float, Float>? = null
    var bestDist = Float.MAX_VALUE

    for (r in 0 until gridRows) {
        for (c in 0 until gridCols) {
            val cx = (c * cellW).coerceIn(0f, maxX)
            val cy = (r * cellH).coerceIn(0f, maxY)
            val rect = Rect(cx, cy, cx + wPx, cy + hPx)
            if (!hasCollision(rect, widget.id, allWidgets, totalW, totalH)) {
                val dist = hypot(cx - targetX, cy - targetY)
                if (dist < bestDist) {
                    bestDist = dist
                    bestPos = cx to cy
                }
            }
        }
    }
    return bestPos
}

@Composable
private fun OutlineActionChip(text: String, accent: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, accent.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = accent, fontWeight = FontWeight.Bold, fontSize = 11.sp)
    }
}

@Composable
fun DashScreen(data: RbTelemetry, profile: CarProfile) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val widgets by DashLayoutStore.widgets.collectAsState()
    val uiScale by DashLayoutStore.uiScale.collectAsState()
    val allWidgetsState by rememberUpdatedState(widgets)
    var editMode by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var newStyle by remember { mutableStateOf(DashWidgetStyle.DIAL) }

    val shiftActive = data.connected && data.rpm >= (profile.redlineRpm - 500f).toInt()
    val knockActive = data.connected && data.knockActive

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = Color(0xFF161B26),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFE2E8F0),
            title = {
                Text(
                    if (newStyle == DashWidgetStyle.DIAL) "ДОБАВИТЬ КРУГЛЫЙ БУДИЛЬНИК" else "ДОБАВИТЬ ЦИФРОВУЮ ПЛИТКУ",
                    fontWeight = FontWeight.Black,
                    fontSize = 14.sp,
                    color = rememberAppAccentColor(),
                    maxLines = 1,
                    softWrap = false,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            },
            text = {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxWidth().height(230.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(DashGaugeType.entries) { gType ->
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF0F172A))
                                .border(1.dp, Color(0xFF334155), RoundedCornerShape(8.dp))
                                .clickable {
                                    DashLayoutStore.addWidget(ctx, gType, newStyle)
                                    showAddDialog = false
                                }
                                .padding(horizontal = 10.dp, vertical = 9.dp)
                        ) {
                            Text(gType.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            },
            confirmButton = {
                OutlineActionChip("ОТМЕНА", Color(0xFF94A3B8)) { showAddDialog = false }
            }
        )
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val totalW = constraints.maxWidth.toFloat().coerceAtLeast(100f)
            val totalH = constraints.maxHeight.toFloat().coerceAtLeast(100f)
            val gridCols = 48
            val gridRows = 24
            val cellW = totalW / gridCols
            val cellH = totalH / gridRows

            // Геометрия стандартной колонки плашек привязывается к высоте главного тахометра.
            val primaryCfg = widgets.firstOrNull { it.isPrimary && it.type == DashGaugeType.TACHO }
            val stdTop = (primaryCfg?.yNorm ?: 0.04f) * totalH
            val primaryH = primaryCfg?.let { widgetSizePx(it, totalW, totalH).second } ?: (totalH * 0.6f)
            val stdGapPx = totalH * 0.012f
            val stdTileH = ((primaryH - stdGapPx * 4f) / 5f).coerceAtLeast(totalH * 0.05f)

            if (editMode) {
                Canvas(Modifier.fillMaxSize()) {
                    for (c in 1 until gridCols) {
                        val x = c * cellW
                        val isMajor = c % 6 == 0
                        drawLine(
                            color = if (isMajor) Color(0xFF334155) else Color(0xFF172033),
                            start = Offset(x, 0f),
                            end = Offset(x, totalH),
                            strokeWidth = if (isMajor) 1.5f else 0.8f
                        )
                    }
                    for (r in 1 until gridRows) {
                        val y = r * cellH
                        val isMajor = r % 4 == 0
                        drawLine(
                            color = if (isMajor) Color(0xFF334155) else Color(0xFF172033),
                            start = Offset(0f, y),
                            end = Offset(totalW, y),
                            strokeWidth = if (isMajor) 1.5f else 0.8f
                        )
                    }
                }
            }


            widgets.forEach { wItem ->
                key(wItem.id) {
                    val currentWidget by rememberUpdatedState(wItem)
                    // Пока плашки стоят в нетронутом стандартном наборе, их высота и шаг
                    // вычисляются от размера тахометра. Любое ручное перемещение или
                    // масштабирование отключает эту привязку и использует сохранённые координаты.
                    val stdIdx = STANDARD_TILE_IDS.indexOf(wItem.id).takeIf { idx ->
                        idx >= 0 &&
                            wItem.style == DashWidgetStyle.TILE &&
                            wItem.scale == 1f &&
                            wItem.xNorm == 0.39f &&
                            kotlin.math.abs(wItem.yNorm - STANDARD_TILE_Y[idx]) < 0.002f
                    }
                    val (wPx, baseH) = widgetSizePx(wItem, totalW, totalH)
                    val hPx = if (stdIdx != null) stdTileH else baseH
                    val startY = if (stdIdx != null) stdTop + stdIdx * (stdTileH + stdGapPx) else wItem.yNorm * totalH

                    var isDragging by remember(wItem.id) { mutableStateOf(false) }
                    var posX by remember(wItem.id, totalW) { mutableFloatStateOf(wItem.xNorm * totalW) }
                    var posY by remember(wItem.id, totalH) { mutableFloatStateOf(startY) }

                    LaunchedEffect(wItem.xNorm, wItem.yNorm, totalW, totalH, stdIdx) {
                        if (!isDragging) {
                            posX = wItem.xNorm * totalW
                            posY = startY
                        }
                    }

                    val itemW = with(density) { wPx.toDp() }
                    val itemH = with(density) { hPx.toDp() }

                    Box(
                        Modifier
                            .offset { IntOffset(posX.roundToInt(), posY.roundToInt()) }
                            .then(
                                if (editMode) {
                                    Modifier.pointerInput(wItem.id, totalW, totalH) {
                                        detectDragGestures(
                                            onDragStart = { isDragging = true },
                                            onDragCancel = { isDragging = false },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                val (cw, ch) = widgetSizePx(currentWidget, totalW, totalH)
                                                posX = (posX + dragAmount.x).coerceIn(0f, (totalW - cw).coerceAtLeast(0f))
                                                posY = (posY + dragAmount.y).coerceIn(0f, (totalH - ch).coerceAtLeast(0f))
                                            },
                                            onDragEnd = {
                                                isDragging = false
                                                val (cw, ch) = widgetSizePx(currentWidget, totalW, totalH)
                                                val maxX = (totalW - cw).coerceAtLeast(0f)
                                                val maxY = (totalH - ch).coerceAtLeast(0f)
                                                val snappedCol = (posX / cellW).roundToInt().coerceIn(0, gridCols - 1)
                                                val snappedRow = (posY / cellH).roundToInt().coerceIn(0, gridRows - 1)
                                                val candX = (snappedCol * cellW).coerceIn(0f, maxX)
                                                val candY = (snappedRow * cellH).coerceIn(0f, maxY)
                                                val candRect = Rect(candX, candY, candX + cw, candY + ch)
                                                val finalPos = if (!hasCollision(candRect, currentWidget.id, allWidgetsState, totalW, totalH)) {
                                                    candX to candY
                                                } else {
                                                    findNearestFreeSlot(candX, candY, currentWidget, allWidgetsState, totalW, totalH, cellW, cellH, gridCols, gridRows)
                                                        ?: (currentWidget.xNorm * totalW to currentWidget.yNorm * totalH)
                                                }
                                                posX = finalPos.first
                                                posY = finalPos.second
                                                DashLayoutStore.updateWidget(
                                                    ctx,
                                                    currentWidget.copy(
                                                        xNorm = (finalPos.first / totalW).coerceIn(0f, 0.96f),
                                                        yNorm = (finalPos.second / totalH).coerceIn(0f, 0.96f)
                                                    )
                                                )
                                            }
                                        )
                                    }
                                } else Modifier
                            )
                    ) {
                        if (wItem.style == DashWidgetStyle.DIAL) {
                            when (wItem.type) {
                                DashGaugeType.TACHO -> {
                                    NismoDial(
                                        title = "TACHO",
                                        subtitle = "x1000 r/min",
                                        value = data.rpm.toFloat(),
                                        maxValue = 10000f,
                                        majorStep = 1000f,
                                        redlineStart = profile.redlineRpm,
                                        labelDivisor = 1000f,
                                        digitalText = data.rpm.toString(),
                                        compact = !wItem.isPrimary,
                                        hasLamp = true,
                                        lampActive = shiftActive,
                                        lampColor = Color(0xFF22C55E),
                                        modifier = Modifier.size(itemW, itemH)
                                    )
                                }
                                DashGaugeType.SPEED -> {
                                    NismoDial(
                                        title = "NISMO",
                                        subtitle = "km/h",
                                        value = data.speedKmh.toFloat(),
                                        maxValue = 320f,
                                        majorStep = 40f,
                                        redlineStart = 280f,
                                        labelDivisor = 1f,
                                        digitalText = data.speedKmh.toString(),
                                        compact = !wItem.isPrimary,
                                        hasLamp = true,
                                        lampActive = knockActive,
                                        lampColor = Color(0xFFEF4444),
                                        modifier = Modifier.size(itemW, itemH)
                                    )
                                }
                                else -> {
                                    NismoDial(
                                        title = wItem.type.shortTitle,
                                        subtitle = wItem.type.unit,
                                        value = wItem.type.extractValue(data),
                                        maxValue = wItem.type.maxValue,
                                        majorStep = wItem.type.majorStep,
                                        redlineStart = wItem.type.redlineStart,
                                        labelDivisor = 1f,
                                        digitalText = wItem.type.formatDigital(data),
                                        compact = true,
                                        lampActive = wItem.type.isWarning(data),
                                        modifier = Modifier.size(itemW, itemH)
                                    )
                                }
                            }
                        } else {
                            val isWarn = when (wItem.type) {
                                DashGaugeType.TACHO -> shiftActive
                                DashGaugeType.SPEED -> knockActive
                                else -> wItem.type.isWarning(data)
                            }
                            Row(
                                Modifier
                                    .size(itemW, itemH)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isWarn) Color(0xFF450A0A) else Color(0xFF141822))
                                    .border(1.dp, if (editMode) Color(0xFFFBBF24) else if (isWarn) Color(0xFFEF4444) else rememberAppBorderColor(), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    wItem.type.shortTitle,
                                    color = Color(0xFF94A3B8),
                                    fontSize = (10f * wItem.scale).coerceIn(8f, 18f).sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    wItem.type.formatDigital(data),
                                    color = if (isWarn) Color(0xFFFCA5A5) else Color.White,
                                    fontSize = (12.5f * wItem.scale).coerceIn(9f, 22f).sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                        if (editMode) {
                            Row(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF0F172A).copy(alpha = 0.92f))
                                    .border(1.dp, Color(0xFFFBBF24), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Remove,
                                    contentDescription = "Уменьшить",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp).clickable {
                                        val nextScale = (currentWidget.scale - 0.10f).coerceIn(0.55f, 1.65f)
                                        DashLayoutStore.updateWidget(ctx, currentWidget.copy(scale = nextScale))
                                    }
                                )
                                Icon(
                                    Icons.Rounded.Add,
                                    contentDescription = "Увеличить",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp).clickable {
                                        val nextScale = (currentWidget.scale + 0.10f).coerceIn(0.55f, 1.65f)
                                        val candidate = currentWidget.copy(scale = nextScale)
                                        val (cw, ch) = widgetSizePx(candidate, totalW, totalH)
                                        val curX = (candidate.xNorm * totalW).coerceIn(0f, (totalW - cw).coerceAtLeast(0f))
                                        val curY = (candidate.yNorm * totalH).coerceIn(0f, (totalH - ch).coerceAtLeast(0f))
                                        val rect = Rect(curX, curY, curX + cw, curY + ch)
                                        if (!hasCollision(rect, candidate.id, allWidgetsState, totalW, totalH)) {
                                            DashLayoutStore.updateWidget(
                                                ctx,
                                                candidate.copy(xNorm = curX / totalW, yNorm = curY / totalH)
                                            )
                                        }
                                    }
                                )
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Удалить",
                                    tint = Color(0xFFFB7185),
                                    modifier = Modifier.size(16.dp).clickable {
                                        DashLayoutStore.removeWidget(ctx, wItem.id)
                                    }
                                )
                            }
                        }
                    }
                }
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (editMode) Color(0xFF16A34A) else Color(0xFF1E293B).copy(alpha = 0.85f))
                    .border(1.dp, if (editMode) Color(0xFF4ADE80) else Color(0xFF475569), CircleShape)
                    .clickable { editMode = !editMode },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (editMode) Icons.Rounded.Check else Icons.Rounded.Edit,
                    contentDescription = "Настроить экран приборов",
                    tint = Color.White,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        if (editMode) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF161B26))
                    .border(1.dp, rememberAppBorderColor(), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlineActionChip("+ БУДИЛЬНИК", rememberAppAccentColor()) {
                    newStyle = DashWidgetStyle.DIAL
                    showAddDialog = true
                }
                OutlineActionChip("+ ПЛИТКА", Color(0xFF4ADE80)) {
                    newStyle = DashWidgetStyle.TILE
                    showAddDialog = true
                }
                OutlineActionChip("ШРИФТ -", Color(0xFFE2E8F0)) {
                    DashLayoutStore.changeUiScale(ctx, -0.05f)
                }
                Text(
                    "${(uiScale * 100).roundToInt()}%",
                    color = Color(0xFFFBBF24),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                OutlineActionChip("ШРИФТ +", Color(0xFFE2E8F0)) {
                    DashLayoutStore.changeUiScale(ctx, 0.05f)
                }
                OutlineActionChip("СТАНДАРТ", Color(0xFFFBBF24)) {
                    DashLayoutStore.resetToDefault(ctx)
                }
                OutlineActionChip("ОЧИСТИТЬ", Color(0xFFFB7185)) {
                    DashLayoutStore.clearAll(ctx)
                }
            }
        }
    }
}