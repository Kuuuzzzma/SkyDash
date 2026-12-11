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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.*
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

private fun openLogsFolder(ctx: Context): String {
    val dir = ConsultManager.getLogsDir(ctx)
    // Всегда копируем путь — это надёжный fallback для любого файлового менеджера.
    runCatching {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("logs_path", dir.absolutePath))
    }

    // 1) Пробуем открыть папку через FileProvider.
    val openedByProvider = runCatching {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", dir)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "resource/folder")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            clipData = ClipData.newRawUri("logs", uri)
        }
        val chooser = Intent.createChooser(intent, "Открыть папку логов")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(chooser)
        true
    }.getOrDefault(false)
    if (openedByProvider) return "Папка логов: ${dir.absolutePath} (путь скопирован)"

    // 2) SAF на Documents/MyNissan_Logs.
    val openedBySaf = runCatching {
        val externalRoot = Environment.getExternalStorageDirectory().absolutePath
        val relative = dir.absolutePath.removePrefix("$externalRoot/").trimStart('/', '\\')
        val docUri = DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents",
            "primary:$relative"
        )
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, docUri)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(intent)
        true
    }.getOrDefault(false)
    if (openedBySaf) return "Папка логов: ${dir.absolutePath} (путь скопирован)"

    return "Путь к логам скопирован: ${dir.absolutePath}"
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
    onStartNewCsvSession: () -> Unit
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
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    LogsOutlineBtn("ВСЕ ДАТЧИКИ", false, accentColor, Modifier.weight(1f)) {
                        SensorSelectionStore.selectAll(ctx)
                        sensorDlg = "ALL"
                        onStatusTextChange("Показываю список датчиков полного лога")
                    }
                    LogsOutlineBtn("ТРЕК (БЫСТРО)", false, accentColor, Modifier.weight(1f)) {
                        SensorSelectionStore.selectTrackPreset(ctx)
                        sensorDlg = "TRACK"
                        onStatusTextChange("Показываю список датчиков трек-лога")
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    LogsOutlineBtn("ГДЕ ЛОГИ?", false, accentColor, Modifier.weight(1f)) {
                        onStatusTextChange(openLogsFolder(ctx))
                    }
                    LogsOutlineBtn("ОБНОВИТЬ СПИСОК", false, accentColor, Modifier.weight(1f)) {
                        val newCsv = ConsultManager.listCsvLogs(ctx).filter { it.extension == "csv" }
                        val newKnock = listKnockFiles(ctx)
                        onCsvFilesListChange(newCsv)
                        onKnockArchiveFilesChange(newKnock)
                        onStatusTextChange("Список логов обновлён (${newCsv.size} CSV, ${newKnock.size} отчётов)")
                    }
                }
            }
            LogsOutlineBtn(
                text = if (isRecordingCsv) "ОСТАНОВИТЬ ЗАПИСЬ ($csvRowsCount)" else "НАЧАТЬ ЗАПИСЬ ЛОГА (CSV)",
                active = !isRecordingCsv,
                accent = accentColor,
                danger = isRecordingCsv,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isRecordingCsv) {
                    onIsRecordingCsvChange(false)
                    if (alwaysRecord) {
                        onAlwaysRecordChange(false)
                        AutoLogPrefs.setAlwaysRecord(ctx, false)
                    }
                    onCsvFilesListChange(ConsultManager.listCsvLogs(ctx).filter { it.extension == "csv" })
                    onStatusTextChange("Лог сохранён (${activeCsvFile?.name}, строк: $csvRowsCount)")
                } else {
                    if (!online) {
                        onStatusTextChange("Нет связи с ЭБУ — подключите адаптер или включите ДЕМО")
                        return@LogsOutlineBtn
                    }
                    onStartNewCsvSession()
                    onStatusTextChange("Запись лога запущена")
                }
            }
        }
        // Счётчик обновлений: после удаления файла список пересобирается сразу же.
        var filesRefreshTick by remember { mutableIntStateOf(0) }
        val localCsvFiles = remember(isRecordingCsv, csvFilesList, retentionDays, filesRefreshTick) {
            val localDir = File(ctx.filesDir, "csv_logs")
            val fromLocal = if (localDir.exists()) {
                localDir.listFiles()?.filter { it.isFile && it.extension == "csv" } ?: emptyList()
            } else emptyList()
            (fromLocal + csvFilesList).distinctBy { it.name }.sortedByDescending { it.lastModified() }
        }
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
                "СОХРАНЁННЫЕ ЛОГИ ПОЕЗДОК (${localCsvFiles.size}) • ХРАНЕНИЕ $retentionDays ДН.",
                color = Color(0xFF94A3B8),
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.5.sp
            )
            if (localCsvFiles.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        "Записанных CSV-логов пока нет — включите «Писать логи всегда» или нажмите «Начать запись»",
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
                    localCsvFiles.forEach { file ->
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
                            Text("ОТКРЫТЬ ›", color = accentColor, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            Text(
                                "×",
                                color = Color(0xFFFCA5A5),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable {
                                        val removed = file.delete()
                                        onCsvFilesListChange(ConsultManager.listCsvLogs(ctx).filter { it.extension == "csv" })
                                        filesRefreshTick++
                                        onStatusTextChange(
                                            if (removed) "Лог удалён: ${file.name}"
                                            else "Не удалось удалить лог: ${file.name}"
                                        )
                                    }
                                    .padding(horizontal = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
