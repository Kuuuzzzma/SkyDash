package com.mynissan.skyline.screens.logs

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.provider.DocumentsContract
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.mynissan.skyline.AutoLogPrefs
import com.mynissan.skyline.CarProfileStore
import com.mynissan.skyline.ConsultCsvLogger
import com.mynissan.skyline.ConsultManager
import com.mynissan.skyline.ConsultParam
import com.mynissan.skyline.LogsOutlineBtn
import com.mynissan.skyline.SensorSelectionStore
import com.mynissan.skyline.listKnockFiles
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun LogsMiniToggle(checked: Boolean, accent: Color) {
    Box(
        Modifier
            .width(34.dp)
            .height(18.dp)
            .clip(CircleShape)
            .background(if (checked) accent else Color(0xFF1E293B))
            .border(1.dp, if (checked) accent else Color(0xFF475569), CircleShape)
            .padding(2.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(if (checked) Color.White else Color(0xFF94A3B8))
        )
    }
}

private fun sendLogFile(ctx: Context, file: File): String {
    return runCatching {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = if (file.extension.equals("csv", true)) "text/csv" else "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "SkyDash log: ${file.name}")
            putExtra(Intent.EXTRA_TEXT, "Лог SkyDash: ${file.name}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            clipData = ClipData.newRawUri("log", uri)
        }
        val chooser = Intent.createChooser(intent, "Отправить лог").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(chooser)
        "Отправлен лог: ${file.name}"
    }.getOrElse { e -> "Ошибка отправки лога: ${e.message ?: e}" }
}

private fun sensorLabel(param: ConsultParam): String = when (param) {
    ConsultParam.RPM -> "Обороты двигателя (RPM)"
    ConsultParam.COOLANT -> "Температура ОЖ"
    ConsultParam.TPS -> "Дроссель (TPS)"
    ConsultParam.SPEED -> "Скорость"
    ConsultParam.MAF -> "Расход воздуха (MAF)"
    ConsultParam.INJ -> "Впрыск / форсунки"
    ConsultParam.TIMING -> "Угол зажигания (УОЗ)"
    ConsultParam.LOAD_TP -> "Нагрузка TP"
    ConsultParam.BATTERY -> "Напряжение АКБ"
    ConsultParam.O2 -> "Лямбда (O2)"
    ConsultParam.AAC -> "Клапан ХХ (AAC)"
    ConsultParam.SELF_LEARN -> "Самообучение"
    ConsultParam.FLAGS -> "Флаги / состояния"
}

@Composable
fun ColumnScope.LogsCsvTab(
    ctx: Context,
    online: Boolean,
    autoLogOnConnect: Boolean,
    accentColor: Color,
    panelBorderColor: Color,
    alwaysRecord: Boolean,
    onAlwaysRecordChange: (Boolean) -> Unit,
    retentionDays: Int,
    onRetentionDaysChange: (Int) -> Unit,
    isRecordingCsv: Boolean,
    onIsRecordingCsvChange: (Boolean) -> Unit,
    csvRowsCount: Int,
    activeCsvFile: File?,
    csvFilesList: List<File>,
    onCsvFilesListChange: (List<File>) -> Unit,
    onKnockArchiveFilesChange: (List<File>) -> Unit,
    onStatusTextChange: (String) -> Unit,
    onOpenFile: (File) -> Unit,
    onStartNewCsvSession: () -> Unit,
    manualLogging: Boolean,
    onManualLoggingChange: (Boolean) -> Unit,
    manualLogRows: Int,
    manualLogFileName: String?
) {
    var sensorDlg by remember { mutableStateOf<String?>(null) }
    val trackSensors = setOf(ConsultParam.RPM, ConsultParam.COOLANT, ConsultParam.TPS, ConsultParam.TIMING)

    if (sensorDlg != null) {
        AlertDialog(
            onDismissRequest = { sensorDlg = null },
            containerColor = Color(0xFF161B26),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFE2E8F0),
            title = {
                Text(
                    if (sensorDlg == "ALL") "ДАТЧИКИ В ОСНОВНОМ ЛОГЕ" else "ДАТЧИКИ В ТРЕК-ЛОГЕ",
                    fontWeight = FontWeight.Black,
                    fontSize = 14.sp
                )
            },
            text = {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val params = ConsultParam.entries
                    params.forEach { p ->
                        val tracked = sensorDlg == "ALL" || trackSensors.contains(p)
                        Text(
                            "${if (tracked) "✓" else "·"} ${sensorLabel(p)}",
                            color = if (tracked) accentColor else Color(0xFF64748B),
                            fontSize = 11.sp,
                            fontWeight = if (tracked) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            },
            confirmButton = {
                LogsOutlineBtn("ПОНЯТНО", false, accentColor, Modifier.width(110.dp)) { sensorDlg = null }
            }
        )
    }

    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier
                .weight(1.25f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "ЗАПИСЬ ОСНОВНОГО ЛОГА",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.6.sp
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF0F172A))
                        .border(1.dp, if (alwaysRecord) accentColor else Color(0xFF1E293B), RoundedCornerShape(8.dp))
                        .clickable {
                            val next = !alwaysRecord
                            onAlwaysRecordChange(next)
                            AutoLogPrefs.setAlwaysRecord(ctx, next)
                        }
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Писать логи всегда",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    LogsMiniToggle(checked = alwaysRecord, accent = accentColor)
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF0F172A))
                        .border(1.dp, if (autoLogOnConnect) accentColor else Color(0xFF1E293B), RoundedCornerShape(8.dp))
                        .clickable {
                            val next = !autoLogOnConnect
                            CarProfileStore.setAutoLogOnConnect(ctx, next)
                            onStatusTextChange(if (next) "Лог будет автоматически запускаться при подключении к авто" else "Автозапуск лога отключён")
                        }
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Начинать лог при подключении авто",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    LogsMiniToggle(checked = autoLogOnConnect, accent = accentColor)
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        "Автоудаление старых логов через:",
                        color = Color(0xFF94A3B8),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf(1, 3, 5).forEach { days ->
                            LogsOutlineBtn(
                                text = "$days дн",
                                active = retentionDays == days,
                                accent = accentColor,
                                modifier = Modifier.weight(1f)
                            ) {
                                onRetentionDaysChange(days)
                                AutoLogPrefs.setRetentionDays(ctx, days)
                                val deleted = AutoLogPrefs.purgeExpiredLogs(ctx, days)
                                onCsvFilesListChange(ConsultManager.listCsvLogs(ctx).filter { it.extension == "csv" })
                                onKnockArchiveFilesChange(listKnockFiles(ctx))
                                onStatusTextChange(if (deleted > 0) "Удалено старых логов: $deleted" else "Хранение логов: $days дн.")
                            }
                        }
                    }
                }
                                val trackPreset = setOf(ConsultParam.RPM, ConsultParam.COOLANT, ConsultParam.TPS, ConsultParam.TIMING)
                val selectedTrackMode = SensorSelectionStore.enabledParams.collectAsState().value == trackPreset
                Text(
                    "Режим записи лога (какие параметры писать в файл):",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    LogsOutlineBtn("Все датчики", active = !selectedTrackMode, accent = accentColor, modifier = Modifier.weight(1f)) {
                        SensorSelectionStore.selectAll(ctx)
                        onStatusTextChange("Режим записи: все датчики (полный лог)")
                    }
                    LogsOutlineBtn("Трек", active = selectedTrackMode, accent = accentColor, modifier = Modifier.weight(1f)) {
                        SensorSelectionStore.selectTrackPreset(ctx)
                        onStatusTextChange("Режим записи: трек (RPM/ОЖ/TPS/УОЗ)")
                    }
                }
                LogsOutlineBtn(
                    text = if (manualLogging) "● Идёт запись... ($manualLogRows)" else "Записать лог",
                    active = manualLogging,
                    accent = accentColor,
                    danger = false,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (manualLogging) {
                        ConsultCsvLogger.stop()
                        onManualLoggingChange(false)
                        onCsvFilesListChange(ConsultManager.listCsvLogs(ctx).filter { it.extension == "csv" })
                        onKnockArchiveFilesChange(listKnockFiles(ctx))
                        onStatusTextChange("Запись лога остановлена${manualLogFileName?.let { " — $it" } ?: ""}")
                    } else {
                        // Ручной лог всегда полный: ConsultCsvLogger пишет фиксированный
                        // набор колонок всех датчиков ЭБУ + АКПП (Gear/ATF/Turbine/LockUp/
                        // LinePressure и т.д.), независимо от переключателя «Все датчики / Трек».
                        ConsultCsvLogger.start(ctx)
                        if (ConsultCsvLogger.isLogging.value) {
                            onManualLoggingChange(true)
                            onStatusTextChange("Ручная запись лога запущена (все датчики, включая АКПП)")
                        } else {
                            onStatusTextChange("Не удалось запустить запись лога")
                        }
                    }
                }
            }
        }

        // Правая колонка: записанные логи (файлы) с действиями "Отправить" / "Удалить"
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                "ЗАПИСАННЫЕ ЛОГИ (${csvFilesList.size})",
                color = Color(0xFF94A3B8),
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.6.sp
            )
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (csvFilesList.isEmpty()) {
                    Text("Файлов логов пока нет", color = Color(0xFF64748B), fontSize = 10.sp)
                }
                csvFilesList.forEach { file ->
                    val sizeKb = (file.length() / 1024L).coerceAtLeast(1L)
                    val dateStr = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(file.lastModified()))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0F172A))
                            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(8.dp))
                            .clickable { onOpenFile(file) }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(file.name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("$dateStr • ~$sizeKb КБ", color = Color(0xFF94A3B8), fontSize = 10.sp)
                        }
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Отправить лог",
                            tint = accentColor,
                            modifier = Modifier
                                .size(20.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onStatusTextChange(sendLogFile(ctx, file)) }
                                .padding(2.dp)
                        )
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Удалить лог",
                            tint = Color(0xFFFCA5A5),
                            modifier = Modifier
                                .size(20.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    val deletedName = file.name
                                    runCatching { file.delete() }
                                    onCsvFilesListChange(ConsultManager.listCsvLogs(ctx).filter { it.extension == "csv" })
                                    onKnockArchiveFilesChange(listKnockFiles(ctx))
                                    onStatusTextChange("Удалён лог: $deletedName")
                                }
                                .padding(2.dp)
                        )
                    }
                }
            }
        }
    }
}



