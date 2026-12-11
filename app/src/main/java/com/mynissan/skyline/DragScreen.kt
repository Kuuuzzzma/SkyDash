package com.mynissan.skyline

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.mynissan.skyline.screens.drag.DragDynoTab
import com.mynissan.skyline.screens.drag.DragTelemetryTab

internal data class DragRunRecord(
    val timeLabel: String,
    val title: String,
    val valueText: String
)

internal data class DragHelpInfo(
    val title: String,
    val badge: String,
    val body: String
)

internal data class LocalDynoPoint(
    val rpm: Int,
    val hp: Float,
    val torqueNm: Float
)

@Composable
private fun DragOutlineBtn(
    text: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val activeAccent = if (danger) Color(0xFFEF4444) else rememberAppAccentColor()
    val borderCol = when {
        active -> activeAccent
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
            .background(if (active) activeAccent.copy(alpha = 0.16f) else Color(0xFF0F172A))
            .border(if (active) 1.5.dp else 1.dp, borderCol, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textCol,
            fontSize = 10.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun DragHelpBtn(onClick: () -> Unit) {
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
fun DragScreen(d: RbTelemetry) {
    var subTab by remember { mutableIntStateOf(0) }
    var helpInfo by remember { mutableStateOf(null as DragHelpInfo?) }

    var start0Ms by remember { mutableStateOf(null as Long?) }
    var last0to60 by remember { mutableStateOf(null as Float?) }
    var best0to60 by remember { mutableStateOf(null as Float?) }

    var start100Ms by remember { mutableStateOf(null as Long?) }
    var last100to200 by remember { mutableStateOf(null as Float?) }
    var best100to200 by remember { mutableStateOf(null as Float?) }

    var runHistory by remember { mutableStateOf(emptyList<DragRunRecord>()) }
    var dynoMap by remember { mutableStateOf(emptyMap<Int, LocalDynoPoint>()) }

    fun addRecord(title: String, valueText: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        runHistory = (listOf(DragRunRecord(stamp, title, valueText)) + runHistory).take(20)
    }

    // Запись точек виртуального дино-стенда при разгоне с открытым дросселем
    LaunchedEffect(d.rpm, d.estHp, d.estTorqueNm, d.tpsPct) {
        if (d.rpm >= 1800 && d.estHp > 15 && (d.tpsPct >= 65f || d.demoMode)) {
            val bucket = (d.rpm / 200) * 200
            val cur = dynoMap[bucket]
            if (cur == null || d.estHp.toFloat() > cur.hp) {
                dynoMap = dynoMap + (bucket to LocalDynoPoint(bucket, d.estHp.toFloat(), d.estTorqueNm.toFloat()))
            }
        }
    }

    LaunchedEffect(d.speedKmh) {
        val now = System.currentTimeMillis()
        val spd = d.speedKmh

        if (spd <= 1) {
            start0Ms = null
            last0to60 = null
        } else {
            if (start0Ms == null) start0Ms = now
            val st = start0Ms
            if (st != null && spd >= 60 && last0to60 == null) {
                val sec = ((now - st) / 1000f).coerceAtLeast(0.5f)
                last0to60 = sec
                if (best0to60 == null || sec < best0to60!!) best0to60 = sec
                addRecord("0 – 60 км/ч", "%.2f сек".format(sec))
            }
        }

        if (spd < 98) {
            start100Ms = null
            last100to200 = null
        } else if (spd in 100..105 && start100Ms == null && last100to200 == null) {
            start100Ms = now
        } else if (spd >= 200 && start100Ms != null && last100to200 == null) {
            val sec = ((now - start100Ms!!) / 1000f).coerceAtLeast(1.0f)
            last100to200 = sec
            if (best100to200 == null || sec < best100to200!!) best100to200 = sec
            addRecord("100 – 200 км/ч", "%.2f сек".format(sec))
        }
    }

    LaunchedEffect(d.last0to100Sec) {
        val v = d.last0to100Sec
        if (v != null) addRecord("0 – 100 км/ч", "%.2f сек".format(v))
    }

    LaunchedEffect(d.last402mSec) {
        val v = d.last402mSec
        if (v != null) {
            val trap = d.trapSpeed402?.let { " ($it км/ч)" } ?: ""
            addRecord("402 м (1/4 мили)", "%.2f сек$trap".format(v))
        }
    }

    helpInfo?.let { info ->
        AlertDialog(
            onDismissRequest = { helpInfo = null },
            containerColor = Color(0xFF161B26),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFE2E8F0),
            title = {
                Text(info.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
            },
            text = {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0F172A))
                            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(8.dp))
                            .padding(8.dp)
                    ) {
                        Text(info.badge, color = rememberAppAccentColor(), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(info.body, fontSize = 12.sp, lineHeight = 16.sp, color = Color(0xFFCBD5E1))
                }
            },
            confirmButton = {
                DragOutlineBtn("ПОНЯТНО", active = true) { helpInfo = null }
            }
        )
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, rememberAppBorderColor(), RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DragOutlineBtn("ДРАГ-ТЕЛЕМЕТРИЯ (РАЗГОН И 402 М)", subTab == 0, Modifier.weight(1f)) { subTab = 0 }
            DragOutlineBtn("ВИРТУАЛЬНЫЙ ДИНО-СТЕНД (Л.С. / Н·М)", subTab == 1, Modifier.weight(1f)) { subTab = 1 }
            DragOutlineBtn("СБРОСИТЬ ЗАМЕРЫ", active = false, danger = true) {
                ConsultManager.resetPerformanceTimers()
                dynoMap = emptyMap()
                start0Ms = null; last0to60 = null; best0to60 = null
                start100Ms = null; last100to200 = null; best100to200 = null
                runHistory = emptyList()
            }
        }
        if (subTab == 0) {
            DragTelemetryTab(
                d = d,
                best0to60 = best0to60,
                last0to60 = last0to60,
                best100to200 = best100to200,
                last100to200 = last100to200,
                runHistory = runHistory,
                onShowHelp = { helpInfo = it },
                modifier = Modifier.weight(1f)
            )
        } else {
            DragDynoTab(
                d = d,
                dynoMap = dynoMap,
                onShowHelp = { helpInfo = it },
                modifier = Modifier.weight(1f)
            )
        }
    }
}
