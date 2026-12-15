package com.mynissan.skyline

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.mynissan.skyline.screens.logs.LogsCsvTab
import com.mynissan.skyline.screens.logs.LogsKnockChartTab
import com.mynissan.skyline.screens.logs.LogsKnockEventsTab
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object AutoLogPrefs {
    fun isAlwaysRecord(ctx: Context): Boolean =
        ctx.getSharedPreferences("nismo_auto_log_prefs", Context.MODE_PRIVATE)
            .getBoolean("always_record", false)

    fun setAlwaysRecord(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences("nismo_auto_log_prefs", Context.MODE_PRIVATE).edit()
            .putBoolean("always_record", enabled)
            .apply()
    }

    fun getRetentionDays(ctx: Context): Int =
        ctx.getSharedPreferences("nismo_auto_log_prefs", Context.MODE_PRIVATE)
            .getInt("retention_days", 3)

    fun setRetentionDays(ctx: Context, days: Int) {
        ctx.getSharedPreferences("nismo_auto_log_prefs", Context.MODE_PRIVATE).edit()
            .putInt("retention_days", days)
            .apply()
    }

    fun purgeExpiredLogs(ctx: Context, retentionDays: Int): Int {
        val cutoffMs = System.currentTimeMillis() - retentionDays * 24L * 60L * 60L * 1000L
        var deleted = 0
        listOf("csv_logs", "knock_logs").forEach { folder ->
            val dir = File(ctx.filesDir, folder)
            if (dir.exists()) {
                dir.listFiles()?.forEach { file ->
                    if (file.isFile && file.lastModified() < cutoffMs) {
                        if (file.delete()) deleted++
                    }
                }
            }
        }
        return deleted
    }
}

@Composable
internal fun LogsOutlineBtn(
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
            .padding(horizontal = 8.dp, vertical = 7.dp),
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

internal fun saveKnockFile(
    ctx: Context,
    carTitle: String,
    events: List<KnockEvent>,
    maxRetard: Int
): String {
    val dir = File(ctx.filesDir, "knock_logs").apply { mkdirs() }
    val stampFile = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
    val stampHuman = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(Date())
    val file = File(dir, "KNOCK_$stampFile.txt")

    val text = buildString {
        appendLine("=========================================")
        appendLine("ОТЧЁТ ПО ДЕТОНАЦИИ MYNISSAN SKYLINE")
        appendLine("Дата и время: $stampHuman")
        appendLine("Автомобиль: $carTitle")
        appendLine("Макс. откат УОЗ за поездку: -$maxRetard°")
        appendLine("Всего срабатываний датчика: ${events.size}")
        appendLine("=========================================")
        appendLine()
        if (events.isEmpty()) {
            appendLine("РЕЗУЛЬТАТ: Вспышек детонации не зафиксировано (мотор работает чисто).")
        } else {
            appendLine("ХРОНОЛОГИЯ ВСПЫШЕК ДЕТОНАЦИИ:")
            events.forEachIndexed { idx, ev ->
                appendLine("${idx + 1}. [${ev.timeLabel}] ${ev.rpm} об/мин | MAF: %.2f В (%.0f г/с) | Load TP: %.1f мс | Откат УОЗ: -${ev.retardDeg}°".format(ev.mafVolts, ev.mafGs, ev.loadTpMs))
            }
            appendLine()
            appendLine("СОВЕТЫ ПО УСТРАНЕНИЮ ДЕТОНАЦИИ:")
            appendLine("• Заправьте качественный бензин с октановым числом не ниже АИ-98 / АИ-100.")
            appendLine("• Проверьте фактическое давление наддува и работу актуатора вестгейта.")
            appendLine("• Проверьте свечи зажигания (калильное число 7–8 для буста), катушки и давление топлива.")
        }
    }
    file.writeText(text, Charsets.UTF_8)
    return file.name
}

internal fun listKnockFiles(ctx: Context): List<File> {
    val dir = File(ctx.filesDir, "knock_logs")
    if (!dir.exists()) return emptyList()
    return dir.listFiles()?.filter { it.isFile && it.extension == "txt" }
        ?.sortedByDescending { it.lastModified() } ?: emptyList()
}

private fun shareLogFile(ctx: Context, file: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = if (file.extension == "csv") "text/csv" else "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(intent, "Отправить лог ${file.name}"))
    }
}

@Composable
fun LogsTabScreen() {
    val ctx = LocalContext.current
    val data by ConsultManager.telemetry.collectAsState()
    val carProfile by CarProfileStore.profile.collectAsState()
    val accentHex by DashLayoutStore.accentColorHex.collectAsState()
    val borderHex by DashLayoutStore.borderColorHex.collectAsState()
    val enabledParams by SensorSelectionStore.enabledParams.collectAsState()
    val accentColor = Color(accentHex)
    val panelBorderColor = Color(borderHex)

    val knockEvents by KnockTracker.events.collectAsState()
    val tracePoints by KnockTracker.trace.collectAsState()
    val maxRecordedRetard by KnockTracker.maxRetardDeg.collectAsState()

    var subTab by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf("Готов к записи логов поездки и контролю детонации") }

    var alwaysRecord by remember { mutableStateOf(AutoLogPrefs.isAlwaysRecord(ctx)) }
    var retentionDays by remember { mutableIntStateOf(AutoLogPrefs.getRetentionDays(ctx)) }

    var isRecordingCsv by remember { mutableStateOf(false) }
    var activeCsvFile by remember { mutableStateOf(null as File?) }
    var csvRowsCount by remember { mutableIntStateOf(0) }
    var csvFilesList by remember { mutableStateOf(ConsultManager.listCsvLogs(ctx).filter { it.extension == "csv" }) }

    var showKnockArchive by remember { mutableStateOf(false) }
    var knockArchiveFiles by remember { mutableStateOf(listKnockFiles(ctx)) }
    var openedFile by remember { mutableStateOf(null as File?) }

    // Ручная запись лога кнопкой «Записать лог» во вкладке «Логи».
    // ConsultCsvLogger.isLogging — общий флаг записи (могла быть включена и автозаписью).
    var manualLogging by remember { mutableStateOf(false) }
    var manualLogRows by remember { mutableIntStateOf(0) }
    var manualLogFileName by remember { mutableStateOf(null as String?) }

    fun startNewCsvSession() {
        AutoLogPrefs.purgeExpiredLogs(ctx, retentionDays)
        val dir = File(ctx.filesDir, "csv_logs").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val file = File(dir, "SKYLINE_${carProfile.chassis}_$stamp.csv")
        val header = buildString {
            append("Time")
            if (enabledParams.contains(ConsultParam.RPM)) append(",RPM")
            if (enabledParams.contains(ConsultParam.SPEED)) append(",Speed_kmh")
            if (enabledParams.contains(ConsultParam.COOLANT)) append(",Coolant_C")
            if (enabledParams.contains(ConsultParam.TPS)) append(",TPS_V")
            if (enabledParams.contains(ConsultParam.MAF)) append(",MAF_V,MAF_gs")
            if (enabledParams.contains(ConsultParam.INJ)) append(",Inj_ms,Duty_pct")
            if (enabledParams.contains(ConsultParam.TIMING)) append(",Timing_deg")
            if (enabledParams.contains(ConsultParam.LOAD_TP)) append(",Load_TP_ms")
            if (enabledParams.contains(ConsultParam.O2)) append(",O2_V")
            if (enabledParams.contains(ConsultParam.AAC)) append(",AAC_pct")
            if (enabledParams.contains(ConsultParam.BATTERY)) append(",Batt_V")
            append(",Knock_Retard_deg")
            // Колонки АКПП (TCU 0xEA) — пишутся всегда, когда есть данные.
            append(",Gear,Range,ATF_C,Turbine_RPM,LockUp_pct,LinePressure_pct,TCU_TPS_V,TCU_Batt_V")
        }
        file.writeText(header + "\n", Charsets.UTF_8)
        activeCsvFile = file
        csvRowsCount = 0
        isRecordingCsv = true
        csvFilesList = ConsultManager.listCsvLogs(ctx).filter { it.extension == "csv" }
    }

    LaunchedEffect(alwaysRecord, retentionDays, data.connected, data.demoMode) {
        val removed = AutoLogPrefs.purgeExpiredLogs(ctx, retentionDays)
        if (removed > 0) {
            csvFilesList = ConsultManager.listCsvLogs(ctx).filter { it.extension == "csv" }
            knockArchiveFiles = listKnockFiles(ctx)
        }
        if (alwaysRecord && !isRecordingCsv && (data.connected || data.demoMode)) {
            startNewCsvSession()
            statusText = "Автозапись лога запущена (хранение: $retentionDays дн.)"
        }
    }

    LaunchedEffect(isRecordingCsv, data.rpm, data.speedKmh, data.maf1Volts, data.timingDeg, data.injPwMs, data.gear, data.atfC, data.turbineRpm, data.lockUpPct, data.linePressurePct) {
        if (isRecordingCsv && activeCsvFile != null && (data.connected || data.demoMode)) {
            val stamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(Date())
            val row = buildString {
                append(stamp)
                if (enabledParams.contains(ConsultParam.RPM)) append(",${data.rpm}")
                if (enabledParams.contains(ConsultParam.SPEED)) append(",${data.speedKmh}")
                if (enabledParams.contains(ConsultParam.COOLANT)) append(",${data.coolantC}")
                if (enabledParams.contains(ConsultParam.TPS)) append(",%.2f".format(Locale.US, data.tpsVolts))
                if (enabledParams.contains(ConsultParam.MAF)) append(",%.3f,%.1f".format(Locale.US, data.maf1Volts, data.mafGs))
                if (enabledParams.contains(ConsultParam.INJ)) append(",%.2f,%.1f".format(Locale.US, data.injPwMs, data.injDutyPct))
                if (enabledParams.contains(ConsultParam.TIMING)) append(",%.1f".format(Locale.US, data.timingDeg))
                if (enabledParams.contains(ConsultParam.LOAD_TP)) append(",%.2f".format(Locale.US, data.loadTpMs))
                if (enabledParams.contains(ConsultParam.O2)) append(",%.2f".format(Locale.US, data.o2Volts))
                if (enabledParams.contains(ConsultParam.AAC)) append(",%.0f".format(Locale.US, data.aacPct))
                if (enabledParams.contains(ConsultParam.BATTERY)) append(",%.2f".format(Locale.US, data.batteryV))
                append(",${if (data.knockActive) data.knockRetardDeg else 0}")
                // Колонки АКПП (TCU 0xEA)
                append(",").append(data.gear?.toString() ?: "")
                append(",").append(data.range)
                append(",").append(data.atfC?.toString() ?: "")
                append(",").append(data.turbineRpm?.toString() ?: "")
                append(",").append("%.1f".format(Locale.US, data.lockUpPct))
                append(",").append("%.1f".format(Locale.US, data.linePressurePct))
                append(",").append("%.2f".format(Locale.US, data.tcuTpsVolts))
                append(",").append("%.2f".format(Locale.US, data.tcuBatteryV))
            }
            runCatching {
                activeCsvFile!!.appendText(row + "\n", Charsets.UTF_8)
                csvRowsCount++
            }
        }
    }

    // Счётчик строк ручного лога (ConsultCsvLogger пишет на каждый кадр из ConsultEngine).
    val isLoggingNow by ConsultManager.isLogging.collectAsState()
    LaunchedEffect(isLoggingNow) {
        if (isLoggingNow) {
            while (ConsultManager.isLogging.value) {
                kotlinx.coroutines.delay(500)
                if (!ConsultManager.isLogging.value) break
                manualLogRows += 1
            }
        }
    }

    openedFile?.let { fileToView ->
        val content = remember(fileToView) {
            runCatching {
                val lines = fileToView.readLines(Charsets.UTF_8)
                if (lines.size > 150) (lines.take(80) + listOf("... [показаны первые 80 из ${lines.size} строк] ...")).joinToString("\n")
                else lines.joinToString("\n")
            }.getOrDefault("Не удалось прочитать файл")
        }
        AlertDialog(
            onDismissRequest = { openedFile = null },
            containerColor = Color(0xFF161B26),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFE2E8F0),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = fileToView.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    LogsOutlineBtn("КОПИРОВАТЬ", false, accentColor) {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("LogFile", content))
                        statusText = "Содержимое файла скопировано в буфер"
                    }
                    LogsOutlineBtn("ОТПРАВИТЬ", false, accentColor) {
                        shareLogFile(ctx, fileToView)
                    }
                }
            },
            text = {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF0A0E17))
                        .border(1.dp, panelBorderColor, RoundedCornerShape(8.dp))
                        .padding(8.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(content, color = Color(0xFFE2E8F0), fontSize = 10.5.sp, lineHeight = 14.sp)
                }
            },
            confirmButton = {
                LogsOutlineBtn("ЗАКРЫТЬ", true, accentColor) { openedFile = null }
            }
        )
    }

    if (showKnockArchive) {
        AlertDialog(
            onDismissRequest = { showKnockArchive = false },
            containerColor = Color(0xFF161B26),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFE2E8F0),
            title = {
                Text("АРХИВ ОТЧЁТОВ ДЕТОНАЦИИ (${knockArchiveFiles.size})", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            },
            text = {
                if (knockArchiveFiles.isEmpty()) {
                    Box(Modifier.fillMaxWidth().height(110.dp), contentAlignment = Alignment.Center) {
                        Text("Сохранённых отчётов детонации пока нет", color = Color(0xFF94A3B8), fontSize = 12.sp, maxLines = 1, softWrap = false )
                    }
                } else {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 230.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        knockArchiveFiles.forEach { file ->
                            val dateStr = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(file.lastModified()))
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0F172A))
                                    .border(1.dp, panelBorderColor, RoundedCornerShape(8.dp))
                                    .clickable {
                                        showKnockArchive = false
                                        openedFile = file
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(file.name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("Сохранено: $dateStr", color = Color(0xFF94A3B8), fontSize = 10.sp)
                                }
                                Text("ОТКРЫТЬ ›", color = accentColor, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                Text(
                                    "×",
                                    color = Color(0xFFFCA5A5),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable {
                                            file.delete()
                                            knockArchiveFiles = listKnockFiles(ctx)
                                        }
                                        .padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                LogsOutlineBtn("ЗАКРЫТЬ", true, accentColor) { showKnockArchive = false }
            }
        )
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, panelBorderColor, RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LogsOutlineBtn(
                text = if (isRecordingCsv) "● ЗАПИСЬ ЛОГА ($csvRowsCount)" else "ОСНОВНОЙ ЛОГ (CSV)",
                active = subTab == 0,
                accent = if (isRecordingCsv) Color(0xFFEF4444) else accentColor,
                modifier = Modifier.weight(1.1f)
            ) { subTab = 0 }
            LogsOutlineBtn(
                text = "ГРАФИК ДЕТОНАЦИИ",
                active = subTab == 1,
                accent = accentColor,
                modifier = Modifier.weight(1f)
            ) { subTab = 1 }
            LogsOutlineBtn(
                text = "ВСПЫШКИ ДЕТОНАЦИИ (${knockEvents.size})",
                active = subTab == 2,
                accent = if (knockEvents.isNotEmpty()) Color(0xFFEF4444) else accentColor,
                modifier = Modifier.weight(1.1f)
            ) { subTab = 2 }
        }
        when (subTab) {
            0 -> {
                LogsCsvTab(
                    ctx = ctx,
                    online = data.connected || data.demoMode,
                    autoLogOnConnect = carProfile.autoLogOnConnect,
                    accentColor = accentColor,
                    panelBorderColor = panelBorderColor,
                    alwaysRecord = alwaysRecord,
                    onAlwaysRecordChange = { alwaysRecord = it },
                    retentionDays = retentionDays,
                    onRetentionDaysChange = { retentionDays = it },
                    isRecordingCsv = isRecordingCsv,
                    onIsRecordingCsvChange = { isRecordingCsv = it },
                    csvRowsCount = csvRowsCount,
                    activeCsvFile = activeCsvFile,
                    csvFilesList = csvFilesList,
                    onCsvFilesListChange = { csvFilesList = it },
                    onKnockArchiveFilesChange = { knockArchiveFiles = it },
                    onStatusTextChange = { statusText = it },
                    onOpenFile = { openedFile = it },
                    onStartNewCsvSession = { startNewCsvSession() },
                    manualLogging = manualLogging,
                    onManualLoggingChange = {
                        manualLogging = it
                        if (it) {
                            manualLogRows = 0
                            manualLogFileName = ConsultManager.currentLogName.value
                        } else {
                            manualLogFileName = null
                        }
                    },
                    manualLogRows = manualLogRows,
                    manualLogFileName = manualLogFileName
                )
            }
            1 -> {
                LogsKnockChartTab(
                    ctx = ctx,
                    accentColor = accentColor,
                    panelBorderColor = panelBorderColor,
                    knockActive = data.knockActive,
                    knockRetardDeg = data.knockRetardDeg,
                    timingDeg = data.timingDeg,
                    maxRecordedRetard = maxRecordedRetard,
                    knockEvents = knockEvents,
                    tracePoints = tracePoints,
                    carTitle = carProfile.shortTitle,
                    onKnockArchiveFilesChange = { knockArchiveFiles = it },
                    onStatusTextChange = { statusText = it }
                )
            }
            else -> {
                LogsKnockEventsTab(
                    ctx = ctx,
                    accentColor = accentColor,
                    panelBorderColor = panelBorderColor,
                    knockEvents = knockEvents,
                    maxRecordedRetard = maxRecordedRetard,
                    carTitle = carProfile.shortTitle,
                    knockArchiveFilesCount = knockArchiveFiles.size,
                    onKnockArchiveFilesChange = { knockArchiveFiles = it },
                    onShowKnockArchiveChange = { showKnockArchive = it },
                    onStatusTextChange = { statusText = it }
                )
            }
        }
    }
}
