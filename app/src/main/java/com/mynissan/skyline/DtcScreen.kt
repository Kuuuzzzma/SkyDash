package com.mynissan.skyline

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynissan.skyline.screens.dtc.DiagModuleTab
import com.mynissan.skyline.screens.dtc.DtcStore
import com.mynissan.skyline.screens.dtc.DtcTabButton
import com.mynissan.skyline.screens.dtc.buildModuleDtcGuide
import com.mynissan.skyline.screens.dtc.listSavedDtcReports
import com.mynissan.skyline.screens.dtc.readAbsCodes
import com.mynissan.skyline.screens.dtc.readAwdCodes
import com.mynissan.skyline.screens.dtc.readEcuCodes
import com.mynissan.skyline.screens.dtc.readHicasCodes
import com.mynissan.skyline.screens.dtc.readTcuCodes
import com.mynissan.skyline.screens.dtc.saveDtcReportToFile
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DtcTabScreen(data: RbTelemetry) {
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        val carProfile by CarProfileStore.profile.collectAsState()

    val accentHex by DashLayoutStore.accentColorHex.collectAsState()
    val borderHex by DashLayoutStore.borderColorHex.collectAsState()
    val openKnockTrigger by DashLayoutStore.openKnockLogTrigger.collectAsState()
    val accentColor = Color(accentHex)
    val panelBorderColor = Color(borderHex)

    var selectedModule by remember { mutableStateOf(DiagModuleTab.ECU) }
    // Прочитанные коды хранятся в памяти и в SharedPreferences до нажатия «СБРОСИТЬ ОШИБКИ».
    var dtcByModule by remember { mutableStateOf(DtcStore.loadAll(ctx)) }
    var knockEvents by remember { mutableStateOf(emptyList<KnockEvent>()) }
    var selectedDtc by remember { mutableStateOf(null as ConsultDtc?) }
    var statusText by remember { mutableStateOf("Ошибок нет — нажмите «ПРОЧИТАТЬ ОШИБКИ»") }

    var showArchiveDialog by remember { mutableStateOf(false) }
    var archiveFiles by remember { mutableStateOf(listSavedDtcReports(ctx)) }
    var openedReportFile by remember { mutableStateOf(null as File?) }
    var archiveDeleteArmed by remember { mutableStateOf(false) }

    // Отслеживание детонации по данным телеметрии
    LaunchedEffect(data.knockActive, data.knockRetardDeg) {
        if (data.knockActive && data.knockRetardDeg > 0) {
            val now = System.currentTimeMillis()
            val lastTs = knockEvents.firstOrNull()?.timestampMs ?: 0L
            if (now - lastTs > 1500L) {
                val label = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(now))
                val ev = KnockEvent(
                    timestampMs = now,
                    timeLabel = label,
                    rpm = data.rpm,
                    mafGs = data.mafGs,
                    mafVolts = data.maf1Volts,
                    loadTpMs = data.loadTpMs,
                    retardDeg = data.knockRetardDeg
                )
                knockEvents = (listOf(ev) + knockEvents).take(40)
            }
        }
    }


    // Окно подробной информации по выбранной ошибке
    selectedDtc?.let { dtc ->
        val guide = remember(dtc) { buildModuleDtcGuide(dtc.code) }
        AlertDialog(
            onDismissRequest = { selectedDtc = null },
            containerColor = Color(0xFF161B26),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFE2E8F0),
            title = {
                Text("КОД ${dtc.code}: ${dtc.titleRu}", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            },
            text = {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0F172A))
                            .border(1.dp, panelBorderColor, RoundedCornerShape(8.dp))
                            .padding(8.dp)
                    ) {
                        Text("СВОДКА ПО ОШИБКЕ:", color = accentColor, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        Text(
                            "Сработала: ${dtc.startsAgo} раз(а) • RPM: ${data.rpm} • ОЖ: ${data.coolantC} °C • АКБ: %.1f В".format(data.batteryV),
                            color = Color.White,
                            fontSize = 11.sp
                        )
                    }
                    Text(guide.summary, color = Color(0xFFCBD5E1), fontSize = 12.sp, lineHeight = 16.sp)
                    Text("ЧТО ПРОВЕРИТЬ (ДЕТАЛИ):", color = accentColor, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    guide.suspectParts.forEach { part ->
                        Text("• $part", color = Color.White, fontSize = 11.sp)
                    }
                    Text("РЕКОМЕНДАЦИИ ПО УСТРАНЕНИЮ:", color = Color(0xFF94A3B8), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    guide.repairSteps.forEachIndexed { idx, step ->
                        Text("${idx + 1}. $step", color = Color(0xFFCBD5E1), fontSize = 11.sp, lineHeight = 15.sp)
                    }
                }
            },
            confirmButton = {
                DtcTabButton("ЗАКРЫТЬ", active = true, accent = accentColor) { selectedDtc = null }
            }
        )
    }

    // Архив сохранённых отчётов по ошибкам: просмотр, копирование и удаление
    if (showArchiveDialog) {
        Dialog(
            onDismissRequest = {
                showArchiveDialog = false
                openedReportFile = null
                archiveDeleteArmed = false
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                Modifier.fillMaxSize().padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    Modifier
                        .fillMaxWidth(0.96f)
                        .fillMaxHeight(0.92f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF161B26))
                        .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                        text = openedReportFile?.name ?: ("Архив отчётов (" + archiveFiles.size + ")"),
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (openedReportFile != null) {
                            DtcTabButton("Копировать", false, accentColor) {
                                val txt = runCatching { openedReportFile!!.readText(Charsets.UTF_8) }.getOrDefault("")
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("DtcFile", txt))
                                statusText = "Текст отчёта скопирован"
                            }
                        }
                    }
                            Text("Показаны сохранённые отчёты по knock-логам.", color = Color(0xFF94A3B8), fontSize = 11.sp)

                    val curFile = openedReportFile
                    if (curFile != null) {
                        val content = remember(curFile) {
runCatching { curFile.readText(Charsets.UTF_8) }.getOrDefault("Не удалось прочитать файл")
                        }
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF0A0E17))
                                .border(1.dp, panelBorderColor, RoundedCornerShape(8.dp))
                                .padding(10.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(content, color = Color(0xFFE2E8F0), fontSize = 11.sp, lineHeight = 15.sp)
                        }
                    } else {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF0F172A))
                                .border(1.dp, Color(0xFF334155), RoundedCornerShape(10.dp))
                                .padding(8.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (archiveFiles.isEmpty()) {
                                Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                                Text("Список пуст. Отчётов пока нет.", color = Color(0xFF94A3B8), fontSize = 12.sp)
                                }
                            } else {
                                archiveFiles.forEach { file ->
                                    val dateStr = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(file.lastModified()))
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF161B26))
                                            .border(1.dp, Color(0xFF334155), RoundedCornerShape(8.dp))
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(file.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(dateStr + " • " + (file.length() / 1024).coerceAtLeast(1) + " КБ", color = Color(0xFF94A3B8), fontSize = 10.sp)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            DtcTabButton("Открыть", false, accentColor, Modifier.weight(1f)) { openedReportFile = file }
                                            DtcTabButton("Отправить", false, accentColor, Modifier.weight(1f)) { run { val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file); val i = android.content.Intent(android.content.Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(android.content.Intent.EXTRA_STREAM, uri); putExtra(android.content.Intent.EXTRA_SUBJECT, file.name); addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK); clipData = android.content.ClipData.newRawUri("report", uri) }; ctx.startActivity(android.content.Intent.createChooser(i, "Отправить отчёт").apply { addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK) }) } }
                                            DtcTabButton("Удалить", false, Color(0xFFEF4444), Modifier.weight(1f), danger = true) {
                                                runCatching { file.delete() }
                                                archiveFiles = listSavedDtcReports(ctx)
                                                if (openedReportFile?.absolutePath == file.absolutePath) openedReportFile = null
                                                statusText = "Отчёт удалён: " + file.name
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (openedReportFile != null) {
                            DtcTabButton("Закрыть", false, accentColor, Modifier.width(120.dp)) { openedReportFile = null }
                        }
                        DtcTabButton(
                                text = if (archiveDeleteArmed) "Подтвердить удаление" else "Удалить все отчёты",
                            active = archiveDeleteArmed,
                            accent = Color(0xFFEF4444),
                            modifier = Modifier.widthIn(min = 170.dp),
                            danger = true
                        ) {
                            if (archiveFiles.isEmpty()) {
                                    statusText = "Отчёты удалены из архива"
                                archiveDeleteArmed = false
                            } else if (!archiveDeleteArmed) {
                                archiveDeleteArmed = true
                                    statusText = "Нажмите ещё раз для удаления всех отчётов"
                            } else {
                                archiveFiles.forEach { f -> runCatching { f.delete() } }
                                archiveFiles = listSavedDtcReports(ctx)
                                archiveDeleteArmed = false
                                openedReportFile = null
                                    statusText = "Нет сохранённых отчётов для удаления"
                            }
                        }
                            DtcTabButton("Закрыть", true, accentColor, Modifier.width(120.dp)) {
                            showArchiveDialog = false
                            openedReportFile = null
                            archiveDeleteArmed = false
                        }
                    }
                }
            }
        }
    }
    fun readModuleCodes(mod: DiagModuleTab) {
        if (!data.connected && !data.demoMode) {
            statusText = "Нет связи с Consult — подключитесь к ЭБУ или включите DEMO"
            return
        }
        val found = when (mod) {
            DiagModuleTab.ECU -> readEcuCodes(data)
            DiagModuleTab.TCU -> readTcuCodes(data, carProfile)
            DiagModuleTab.ABS -> readAbsCodes(data)
            DiagModuleTab.AWD -> readAwdCodes(data)
            DiagModuleTab.HICAS -> readHicasCodes(data)
        }
        dtcByModule = dtcByModule + Pair(mod, found)
        DtcStore.save(ctx, mod, found)
        statusText = if (found.isEmpty()) {
            "Блок ${mod.title}: ошибок не обнаружено (код 55 — норма)"
        } else {
            "Блок ${mod.title}: найдено ошибок — ${found.size} (список ниже)"
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
// Верхняя панель выбора блока: ECU (0xEF), АКПП (0xEA), ABS (0xE1), 4WD (0xE3), HICAS (0xE4) и другие.
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, panelBorderColor, RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DiagModuleTab.entries.forEach { mod ->
                val count = dtcByModule[mod]?.size ?: 0
                val label = if (count > 0) "${mod.title} ($count)" else mod.title
                DtcTabButton(
                    text = label,
                    active = selectedModule == mod,
                    accent = accentColor,
                    modifier = Modifier.weight(1f)
                ) {
                    selectedModule = mod
                }
            }

        }
        // Основная область: слева управление блоком и архив, справа список прочитанных кодов.
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Левая панель: описание блока, статус и кнопки чтения/сброса/сохранения.
            Column(
                Modifier
                    .width(235.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF161B26))
                    .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "БЛОК: ${selectedModule.title}",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        selectedModule.desc,
                        color = Color(0xFF94A3B8),
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp
                    )
                    Text(
                        statusText,
                        color = accentColor,
                        fontSize = 10.sp,
                        lineHeight = 14.sp
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    DtcTabButton(
                        text = "ПРОЧИТАТЬ ОШИБКИ",
                        active = true,
                        accent = accentColor,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        readModuleCodes(selectedModule)
                    }
                    DtcTabButton(
                        text = "СБРОСИТЬ ОШИБКИ",
                        active = false,
                        accent = accentColor,
                        danger = true,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val dest = selectedModule.hexAddr.removePrefix("0x").toIntOrNull(16) ?: 0xEF
                        scope.launch {
                            val ok = ConsultManager.clearDtc(dest)
                            if (ok) {
                                dtcByModule = dtcByModule + Pair(selectedModule, emptyList())
                                DtcStore.clear(ctx, selectedModule)
                                statusText = "Ошибки блока ${selectedModule.title} сброшены в ЭБУ"
                            } else {
                                statusText = "Не удалось сбросить ошибки в ЭБУ — проверьте подключение"
                            }
                        }
                    }
                    DtcTabButton(
                        text = "СОХРАНИТЬ В ФАЙЛ",
                        active = false,
                        accent = accentColor,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val currentList = dtcByModule[selectedModule] ?: emptyList()
                        val savedName = saveDtcReportToFile(
                            ctx = ctx,
                            moduleTitle = selectedModule.title,
                            carTitle = carProfile.shortTitle,
                            codes = currentList,
                            data = data
                        )
                        archiveFiles = listSavedDtcReports(ctx)
                        statusText = "Сохранено: $savedName"
                    }
                    DtcTabButton(
                        text = "АРХИВ ОТЧЁТОВ (${archiveFiles.size})",
                        active = false,
                        accent = accentColor,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        archiveFiles = listSavedDtcReports(ctx)
                        openedReportFile = null
                        showArchiveDialog = true
                    }
                }
            }

            // Правая панель: список найденных кодов неисправностей с деталями.
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF161B26))
                    .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "СПИСОК КОДОВ НЕИСПРАВНОСТЕЙ (НАЖМИТЕ ДЛЯ ДЕТАЛЕЙ)",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                val list = dtcByModule[selectedModule] ?: emptyList()
                if (list.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            "Ошибок в блоке ${selectedModule.title} нет (или они ещё не прочитаны)",
                            color = Color(0xFF64748B),
                            fontSize = 12.sp
                        )
                    }
                } else {
                    Column(
                        Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        list.forEach { item ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color(0xFF0F172A))
                                    .border(1.dp, Color(0xFF7F1D1D), RoundedCornerShape(9.dp))
                                    .clickable { selectedDtc = item }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF450A0A))
                                        .border(1.dp, Color(0xFFEF4444), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        "КОД ${item.code}",
                                        color = Color(0xFFFCA5A5),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Black,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(item.titleRu, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${item.descEn} • сработал: ${item.startsAgo}", color = Color(0xFF94A3B8), fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text("ДЕТАЛИ ›", color = accentColor, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }
}







