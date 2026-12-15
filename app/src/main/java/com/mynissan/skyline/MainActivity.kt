package com.mynissan.skyline

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

enum class NismoTab(val title: String, val icon: ImageVector) {
    DASH("Приборы", Icons.Rounded.Speed),
    SENSORS("Датчики", Icons.Rounded.Analytics),
    MAPS("Карты", Icons.Rounded.GridOn),
    TESTS("Тесты", Icons.Rounded.Build),
    CLIMATE("Климат", Icons.Rounded.AcUnit),
    GEARBOX("АКПП", Icons.Rounded.Tune),
    DRAG("Замеры", Icons.Rounded.Timer),
    FUEL("Расход", Icons.Rounded.LocalGasStation),
    DTC("Ошибки", Icons.Rounded.Warning),
    LOGS("Логи", Icons.Rounded.Description),
    SETTINGS("Настройки", Icons.Rounded.Settings),
}

enum class TopSensorIcon {
    AMBIENT, COOLANT, OIL, EGT, ATF, BATTERY, GPS
}

class MainActivity : ComponentActivity() {
    private val btPermLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    private val notifPermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private fun ensureBtPermissions() {
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val needed = listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
                .filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
            if (needed.isNotEmpty()) btPermLauncher.launch(needed.toTypedArray())
        }
    }

        private fun handleUsbAttachIntent(intent: android.content.Intent?) {
        val action = intent?.action ?: return
        if (action != android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED &&
            action != android.hardware.usb.UsbManager.ACTION_USB_ACCESSORY_ATTACHED
        ) return
        val device = if (android.os.Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(android.hardware.usb.UsbManager.EXTRA_DEVICE, android.hardware.usb.UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra<android.hardware.usb.UsbDevice>(android.hardware.usb.UsbManager.EXTRA_DEVICE)
        }
        runCatching { ConnectionStore.load(this) }
        val devInfo = device?.let { d -> ": ${d.deviceName} VID=${d.vendorId} PID=${d.productId}" } ?: ""
        ConsultDebugLog.add("USB", "Обнаружен USB-адаптер$devInfo. Запрос разрешения/подключение...")
        if (device != null) {
            val usb = getSystemService(Context.USB_SERVICE) as android.hardware.usb.UsbManager
            if (!usb.hasPermission(device)) {
                val pi = android.app.PendingIntent.getBroadcast(
                    this, 1001,
                    android.content.Intent("com.mynissan.skyline.USB_PERMISSION").setPackage(packageName),
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_MUTABLE
                )
                runCatching { usb.requestPermission(device, pi) }
            }
        }
        runCatching { ConsultManager.start(this) }
        runCatching { BackgroundLinkService.start(this) }
    }
override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleUsbAttachIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        val gpsPermLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) GpsSatelliteTracker.start(this)
        }

        ensureBtPermissions()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            gpsPermLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        // Разрешение на уведомления для фонового сервиса (Android 13+)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val notifPerm = Manifest.permission.POST_NOTIFICATIONS
            if (ContextCompat.checkSelfPermission(this, notifPerm) != PackageManager.PERMISSION_GRANTED) {
                notifPermLauncher.launch(notifPerm)
            }
        }

        ConnectionStore.load(this)
        AppSettingsStore.load(this)
        ConsultManager.start(this)
        // «Работать в фоне»: держим foreground-сервис связи активным с самого старта
        if (AppSettingsStore.runInBackground.value) {
            runCatching { BackgroundLinkService.start(this) }
        }
        handleUsbAttachIntent(intent)
        setContent { MyNissanApp() }
    }
}

@Composable
fun MyNissanApp() {
    val ctx = LocalContext.current
    val carProfile by CarProfileStore.profile.collectAsState()
    if (!carProfile.configured) {
        WelcomeSetupScreen(initial = carProfile)
        return
    }

    val uiScale by DashLayoutStore.uiScale.collectAsState()
    val accentHex by DashLayoutStore.accentColorHex.collectAsState()
    val borderHex by DashLayoutStore.borderColorHex.collectAsState()
    val keepScreenOn by DashLayoutStore.keepScreenOn.collectAsState()
    val hiddenTabs by DashLayoutStore.hiddenTabs.collectAsState()
    val voiceStyle by DashLayoutStore.voiceStyleIndex.collectAsState()
    val warnCoolant by DashLayoutStore.warnCoolantC.collectAsState()
    val warnOil by DashLayoutStore.warnOilC.collectAsState()
    val warnKnock by DashLayoutStore.warnKnockDeg.collectAsState()

    val accentColor = Color(accentHex)
    val panelBorderColor = Color(borderHex)
    val baseDensity = LocalDensity.current

    LaunchedEffect(keepScreenOn) {
        val activity = ctx as? Activity ?: return@LaunchedEffect
        if (keepScreenOn) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    CompositionLocalProvider(
        LocalDensity provides Density(
            density = baseDensity.density,
            fontScale = baseDensity.fontScale * uiScale
        )
    ) {
        // Данные из движка: демо-поток обновляет telemetry.value в runDemoCycle, реальный кадр — в decodeAndPublishFrame.
        val data by ConsultManager.telemetry.collectAsState()

        LaunchedEffect(data) {
            KnockTracker.recordTick(data)
        }
        val globalKnockEvents by KnockTracker.events.collectAsState()

        var appTts by remember { mutableStateOf(null as TextToSpeech?) }
        DisposableEffect(ctx) {
            var tts: TextToSpeech? = null
            tts = TextToSpeech(ctx) { st ->
                if (st == TextToSpeech.SUCCESS) {
                    tts?.language = Locale("ru", "RU")
                }
            }
            appTts = tts
            onDispose {
                tts?.stop()
                tts?.shutdown()
            }
        }

        var lastVoiceAlertMs by remember { mutableLongStateOf(0L) }
        LaunchedEffect(data.knockActive, data.knockRetardDeg, data.coolantC, data.oilTempEstC, carProfile.voiceAlertsEnabled) {
            if (!carProfile.voiceAlertsEnabled || (!data.connected && !data.demoMode)) return@LaunchedEffect
            val now = System.currentTimeMillis()
            if (now - lastVoiceAlertMs < 8000L) return@LaunchedEffect

            val phrase = when {
                data.knockActive && data.knockRetardDeg >= warnKnock ->
                    "Внимание! Зафиксирована детонация. Откат зажигания ${data.knockRetardDeg} градуса."
                data.coolantC >= warnCoolant ->
                    "Внимание! Перегрев охлаждающей жидкости. Температура ${data.coolantC} градусов."
                data.oilTempEstC >= warnOil ->
                    "Внимание! Высокая температура масла. ${data.oilTempEstC} градусов."
                else -> null
            }
            if (phrase != null) {
                lastVoiceAlertMs = now
                appTts?.let { engine ->
                    when (voiceStyle) {
                        0 -> { engine.setPitch(0.84f); engine.setSpeechRate(0.90f) }
                        1 -> { engine.setPitch(1.0f); engine.setSpeechRate(1.0f) }
                        else -> { engine.setPitch(1.06f); engine.setSpeechRate(1.12f) }
                    }
                    engine.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, "alert_voice")
                }
            }
        }

        val debugLines by ConsultDebugLog.lines.collectAsState()
        var currentTab by remember { mutableStateOf(NismoTab.DASH) }
        var showConnHistory by remember { mutableStateOf(false) }
        var historySaveNote by remember { mutableStateOf("") }
        var selectedTopSensor by remember { mutableStateOf(null as TopSensorIcon?) }

        val infiniteTransition = rememberInfiniteTransition(label = "knock_blink")
        val knockBlinkAlpha by infiniteTransition.animateFloat(
            initialValue = 1.0f,
            targetValue = 0.25f,
            animationSpec = infiniteRepeatable(
                animation = tween(450, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "knock_alpha"
        )

        var currentTime by remember { mutableStateOf("") }
        LaunchedEffect(Unit) {
            val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
            while (true) {
                currentTime = fmt.format(Date())
                delay(1000L)
            }
        }

        val showAtTab = !carProfile.isManual || data.isAutomatic
        val visibleTabs = remember(showAtTab, hiddenTabs) {
            NismoTab.entries.filter { tab ->
                if (tab == NismoTab.DASH || tab == NismoTab.SETTINGS) return@filter true
                if (tab == NismoTab.GEARBOX && !showAtTab) return@filter false
                !hiddenTabs.contains(tab.name)
            }
        }
        if (!visibleTabs.contains(currentTab)) {
            currentTab = NismoTab.DASH
        }

        selectedTopSensor?.let { sensor ->
            val (title, curVal, peakVal, desc) = when (sensor) {
                TopSensorIcon.AMBIENT -> listOf(
                    "ТЕМПЕРАТУРА НА УЛИЦЕ",
                    data.ambientTempC?.let { (if (it > 0) "+$it °C" else "$it °C") } ?: "Нет данных",
                    "Штатный датчик климата (0xDC)",
                    "Показывает температуру наружного воздуха перед радиатором (доступно при наличии цифрового блока климата на шине Consult)."
                )
                TopSensorIcon.COOLANT -> listOf(
                    "ТЕМПЕРАТУРА АНТИФРИЗА (ОЖ)",
                    if (data.connected) "${data.coolantC} °C" else "—",
                    "Пик за поездку: ${data.peakCoolantC} °C",
                    "Двухконтактный датчик температуры ОЖ на верхнем патрубке ГБЦ. Рабочая норма: 82–95 °C. Выше 100 °C — зона перегрева."
                )
                TopSensorIcon.OIL -> listOf(
                    "ТЕМПЕРАТУРА МОТОРНОГО МАСЛА",
                    if (data.connected) "${data.oilTempEstC} °C" else "—",
                    "Пик за поездку: ${data.peakOilC} °C",
                    "Динамический расчёт на основе ОЖ, оборотов, нагрузки TP, скорости и наличия внешнего маслокулера. Норма: 85–110 °C, критично > 118 °C."
                )
                TopSensorIcon.EGT -> listOf(
                    "ТЕМПЕРАТУРА ВЫХЛОПНЫХ ГАЗОВ (EGT)",
                    if (data.connected) "${data.egtEstC} °C" else "—",
                    "Пик за поездку: ${data.peakEgtC} °C",
                    "Расчётная температура на выпуске перед турбиной по нагрузке TP, расходу воздуха MAF и откату угла зажигания УОЗ. Критично > 920 °C."
                )
                TopSensorIcon.ATF -> listOf(
                    "ТЕМПЕРАТУРА МАСЛА АКПП (ATF)",
                    data.atfC?.let { "$it °C" } ?: "—",
                    "Блок управления: ${data.tcuStatus}",
                    "Датчик температуры рабочей жидкости в поддоне автоматической коробки передач RE4R01A / RE4R03A. Норма: 70–95 °C, перегрев > 110 °C."
                )
                TopSensorIcon.BATTERY -> listOf(
                    "НАПРЯЖЕНИЕ БОРТОВОЙ СЕТИ (АКБ)",
                    if (data.connected && data.batteryV > 0f) "%.2f В".format(data.batteryV) else "—",
                    "Пик оборотов: ${data.peakRpm} об/мин",
                    "Напряжение питания на клемме ЭБУ. На заведённом моторе норма 13.6–14.4 В. Ниже 12.1 В — недозаряд или просадка генератора."
                )
                TopSensorIcon.GPS -> listOf(
                    "ПРИЁМНИК СПУТНИКОВ GPS / ГЛОНАСС",
                    if (data.gpsHasFix) "3D-фиксация (${data.gpsSatellitesCount} спутн.)" else "Поиск спутников (${data.gpsSatellitesCount})",
                    "Макс. расход воздуха: %.2f В".format(data.peakMafVolts),
                    "Количество активных навигационных спутников, используемых модулем S21 для точного трекинга и замеров разгона."
                )
            }
            Dialog(
                onDismissRequest = { selectedTopSensor = null },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Box(
                    Modifier.fillMaxSize().padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth(0.96f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF161B26))
                            .border(1.dp, rememberAppBorderColor(), RoundedCornerShape(14.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(title, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = accentColor, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        SensorTile("ТЕКУЩЕЕ ЗНАЧЕНИЕ", curVal, false, emphasize = false)
                        SensorTile("МАКСИМУМ / СТАТУС", peakVal, false, emphasize = false)
                        Text(desc, fontSize = 13.sp, lineHeight = 18.sp, color = Color(0xFFCBD5E1))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NismoButton("СБРОСИТЬ ПИКИ", Color(0xFF334155)) {
                                ConsultManager.resetPeaks()
                            }
                            NismoButton("ЗАКРЫТЬ", accentColor) {
                                selectedTopSensor = null
                            }
                        }
                    }
                }
            }
        }
        if (showConnHistory) {
            Dialog(
                onDismissRequest = { showConnHistory = false; historySaveNote = "" },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Box(
                    Modifier.fillMaxSize().padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth(0.96f)
                            .fillMaxHeight(0.92f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF161B26))
                            .border(1.dp, rememberAppBorderColor(), RoundedCornerShape(14.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("ИСТОРИЯ ПОДКЛЮЧЕНИЯ", fontWeight = FontWeight.Medium, fontSize = 16.sp, color = Color.White, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(
                            "Авто: " + carProfile.displayTitle + " • ЭБУ: " + (data.ecuId.ifBlank { "—" }) + " • Протокол: " + (data.protocolLabel.ifBlank { "не определён" }),
                            color = Color(0xFFCBD5E1),
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.Normal
                        )
                        Text("Статус: " + data.statusText, color = accentColor, fontSize = 12.sp, fontWeight = FontWeight.Normal, maxLines = 1, softWrap = false)
                        if (historySaveNote.isNotEmpty()) {
                            Text(historySaveNote, color = Color(0xFF4ADE80), fontSize = 11.sp, fontWeight = FontWeight.Normal)
                        }
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF05070B))
                                .border(1.dp, Color(0xFF334155), RoundedCornerShape(8.dp))
                                .padding(8.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            debugLines.takeLast(120).forEach { line ->
                                val col = when {
                                    line.contains("[ERR]") || line.contains("[TIMEOUT]") -> Color(0xFFFCA5A5)
                                    line.contains("[OK]") -> Color(0xFF4ADE80)
                                    line.contains("[INIT]") || line.contains("[ID]") -> accentColor
                                    else -> Color(0xFFCBD5E1)
                                }
                                Text(line, color = col, fontSize = 10.sp, lineHeight = 13.sp)
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NismoButton("ОТПРАВИТЬ", accentColor) {
                                val text = ReportSender.buildLogText(ctx, data.statusText)
                                ReportSender.sendLog(ctx, text) { note -> historySaveNote = note }
                            }
                            NismoButton("В ФАЙЛ", Color(0xFF334155)) {
                                val saved = ConsultManager.saveDebugLogToFile(ctx)
                                historySaveNote = if (saved != null) "Сохранено: " + saved.name else "Ошибка сохранения"
                            }
                            NismoButton("КОПИРОВАТЬ", Color(0xFF334155)) {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("ConsultLog", ConsultDebugLog.dumpText()))
                                historySaveNote = "Скопировано в буфер!"
                            }
                            NismoButton("ЗАКРЫТЬ", accentColor) {
                                showConnHistory = false
                                historySaveNote = ""
                            }
                        }
                    }
                }
            }
        }

        Row(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF0A0C12), Color(0xFF131722))))
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                Modifier
                    .width(84.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF161B26))
                    .border(1.dp, panelBorderColor, RoundedCornerShape(14.dp))
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("NISMO", color = accentColor, fontWeight = FontWeight.Black, fontSize = 14.sp, letterSpacing = 1.sp, maxLines = 1, softWrap = false)
                Spacer(Modifier.height(2.dp))

                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    visibleTabs.forEach { tab ->
                        val selected = tab == currentTab
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) accentColor.copy(alpha = 0.20f) else Color.Transparent)
                                .then(if (selected) Modifier.border(1.dp, accentColor, RoundedCornerShape(10.dp)) else Modifier)
                                .clickable { currentTab = tab }
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                tab.icon,
                                contentDescription = tab.title,
                                tint = if (selected) accentColor else Color(0xFF94A3B8),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                tab.title,
                                color = if (selected) Color.White else Color(0xFF94A3B8),
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF161B26))
                        .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(carProfile.displayTitle, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)

                    // Мигающая векторная иконка детонации (держится до ручного сброса в "Логах")
                    val hasKnock = data.knockActive || globalKnockEvents.isNotEmpty()
                    if (hasKnock) {
                        val iconTint = Color(0xFFEF4444).copy(alpha = knockBlinkAlpha)
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF450A0A).copy(alpha = knockBlinkAlpha))
                                .border(1.dp, iconTint, RoundedCornerShape(6.dp))
                                .clickable {
                                    currentTab = NismoTab.LOGS
                                }
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Canvas(Modifier.size(15.dp)) {
                                val w = size.width
                                val h = size.height
                                val triangle = Path().apply {
                                    moveTo(w * 0.50f, h * 0.12f)
                                    lineTo(w * 0.90f, h * 0.86f)
                                    lineTo(w * 0.10f, h * 0.86f)
                                    close()
                                }
                                drawPath(triangle, iconTint, style = Stroke(width = 1.8f))
                                drawLine(
                                    color = Color.White.copy(alpha = knockBlinkAlpha),
                                    start = Offset(w * 0.50f, h * 0.36f),
                                    end = Offset(w * 0.50f, h * 0.62f),
                                    strokeWidth = 2.0f,
                                    cap = StrokeCap.Round
                                )
                                drawCircle(
                                    color = Color.White.copy(alpha = knockBlinkAlpha),
                                    radius = w * 0.075f,
                                    center = Offset(w * 0.50f, h * 0.74f)
                                )
                            }
                            if (globalKnockEvents.isNotEmpty()) {
                                Text(
                                    text = "${globalKnockEvents.size}",
                                    color = Color(0xFFFCA5A5),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    val ambStr = data.ambientTempC?.let { (if (it > 0) "+$it°" else "$it°") } ?: "—"
                    TopBarIconPill(TopSensorIcon.AMBIENT, accentColor, ambStr, false) {
                        selectedTopSensor = TopSensorIcon.AMBIENT
                    }

                    TopBarIconPill(TopSensorIcon.COOLANT, Color(0xFF60A5FA), if (data.connected) "${data.coolantC}°" else "—", data.coolantC > 100) {
                        selectedTopSensor = TopSensorIcon.COOLANT
                    }
                    TopBarIconPill(TopSensorIcon.OIL, Color(0xFFFBBF24), if (data.connected) "${data.oilTempEstC}°" else "—", data.oilTempEstC > 115) {
                        selectedTopSensor = TopSensorIcon.OIL
                    }
                    TopBarIconPill(TopSensorIcon.EGT, Color(0xFFFB923C), if (data.connected) "${data.egtEstC}°" else "—", data.egtEstC > 920) {
                        selectedTopSensor = TopSensorIcon.EGT
                    }
                    if (showAtTab) {
                        val atfStr = data.atfC?.let { "$it°" } ?: "—"
                        TopBarIconPill(TopSensorIcon.ATF, Color(0xFFC084FC), atfStr, (data.atfC ?: 0) > 110) {
                            selectedTopSensor = TopSensorIcon.ATF
                        }
                    }
                    val voltStr = if (data.connected && data.batteryV > 0f) "%.1fВ".format(data.batteryV) else "—"
                    TopBarIconPill(TopSensorIcon.BATTERY, Color(0xFF4ADE80), voltStr, data.connected && data.batteryV in 0.1f..12.1f) {
                        selectedTopSensor = TopSensorIcon.BATTERY
                    }
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF0F172A))
                            .border(1.dp, if (data.gpsHasFix) Color(0xFF22C55E) else Color(0xFF334155), RoundedCornerShape(6.dp))
                            .clickable { selectedTopSensor = TopSensorIcon.GPS }
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (data.gpsHasFix) Color(0xFF22C55E) else Color(0xFF64748B))
                        )
                        Icon(
                            imageVector = Icons.Rounded.SatelliteAlt,
                            contentDescription = "GPS",
                            tint = if (data.gpsHasFix) Color(0xFF4ADE80) else Color(0xFF94A3B8),
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            "(${data.gpsSatellitesCount})",
                            color = if (data.gpsHasFix) Color.White else Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    val connColor = when {
                        data.demoMode -> Color(0xFFF59E0B)
                        data.connected -> Color(0xFF22C55E)
                        else -> Color(0xFFEF4444)
                    }
                    val connBg = when {
                        data.demoMode -> Color(0xFF451A03)
                        data.connected -> Color(0xFF14532D)
                        else -> Color(0xFF450A0A)
                    }
                    Row(
                        Modifier
                            .widthIn(max = 300.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(connBg)
                            .border(1.dp, connColor, RoundedCornerShape(6.dp))
                            .clickable { showConnHistory = true }
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(connColor)
                        )
                        Text(
                            "ECU",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
// Чистые часы без кнопки карандаша
                    Text(
                        currentTime,
                        color = Color(0xFFE2E8F0),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (currentTab) {
                        NismoTab.DASH -> DashScreen(data, carProfile)
                        NismoTab.SENSORS -> SensorsGridScreen(data, carProfile)
                        NismoTab.MAPS -> MapsTraceScreen(data, carProfile)
                        NismoTab.TESTS -> ActiveTestsScreen(data)
                        NismoTab.CLIMATE -> ClimateTabScreen(data, carProfile)
                        NismoTab.GEARBOX -> GearboxTabScreen(data)
                        NismoTab.DRAG -> DragScreen(data)
                        NismoTab.FUEL -> FuelTripScreen(data)
                        NismoTab.DTC -> DtcTabScreen(data)
                        NismoTab.LOGS -> LogsTabScreen()
                        NismoTab.SETTINGS -> SettingsTabScreen(data, carProfile)
                    }
                }
            }
        }
    }
}
@Composable
private fun TopBarIconPill(
    type: TopSensorIcon,
    accent: Color,
    value: String,
    warn: Boolean,
    onClick: () -> Unit
) {
    val iconColor = if (warn) Color(0xFFFCA5A5) else accent
    Row(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (warn) Color(0xFF450A0A) else Color(0xFF0F172A))
            .border(1.dp, if (warn) Color(0xFFEF4444) else Color(0xFF334155), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Canvas(Modifier.size(15.dp)) {
            val w = size.width
            val h = size.height
            when (type) {
                TopSensorIcon.AMBIENT -> {
                    drawLine(iconColor, Offset(w * 0.35f, h * 0.15f), Offset(w * 0.35f, h * 0.72f), strokeWidth = 2.6f, cap = StrokeCap.Round)
                    drawCircle(iconColor, radius = w * 0.18f, center = Offset(w * 0.35f, h * 0.78f))
                    drawLine(iconColor, Offset(w * 0.62f, h * 0.25f), Offset(w * 0.82f, h * 0.25f), strokeWidth = 1.6f, cap = StrokeCap.Round)
                    drawLine(iconColor, Offset(w * 0.62f, h * 0.45f), Offset(w * 0.78f, h * 0.45f), strokeWidth = 1.6f, cap = StrokeCap.Round)
                    drawLine(iconColor, Offset(w * 0.62f, h * 0.65f), Offset(w * 0.82f, h * 0.65f), strokeWidth = 1.6f, cap = StrokeCap.Round)
                }
                TopSensorIcon.COOLANT -> {
                    drawRoundRect(
                        color = iconColor,
                        topLeft = Offset(w * 0.14f, h * 0.24f),
                        size = Size(w * 0.72f, h * 0.62f),
                        cornerRadius = CornerRadius(2.5f, 2.5f),
                        style = Stroke(width = 1.7f)
                    )
                    drawRect(iconColor, topLeft = Offset(w * 0.64f, h * 0.11f), size = Size(w * 0.18f, h * 0.13f))
                    drawLine(iconColor, Offset(w * 0.14f, h * 0.36f), Offset(w * 0.86f, h * 0.36f), strokeWidth = 1.4f)
                    drawLine(iconColor, Offset(w * 0.14f, h * 0.74f), Offset(w * 0.86f, h * 0.74f), strokeWidth = 1.4f)
                    drawLine(iconColor, Offset(w * 0.32f, h * 0.36f), Offset(w * 0.32f, h * 0.74f), strokeWidth = 1.3f)
                    drawLine(iconColor, Offset(w * 0.50f, h * 0.36f), Offset(w * 0.50f, h * 0.74f), strokeWidth = 1.3f)
                    drawLine(iconColor, Offset(w * 0.68f, h * 0.36f), Offset(w * 0.68f, h * 0.74f), strokeWidth = 1.3f)
                }
                TopSensorIcon.OIL -> {
                    val can = Path().apply {
                        moveTo(w * 0.18f, h * 0.50f)
                        lineTo(w * 0.58f, h * 0.50f)
                        lineTo(w * 0.76f, h * 0.36f)
                        lineTo(w * 0.82f, h * 0.42f)
                        lineTo(w * 0.62f, h * 0.72f)
                        lineTo(w * 0.22f, h * 0.72f)
                        close()
                    }
                    drawPath(can, iconColor, style = Stroke(width = 1.7f))
                    drawLine(iconColor, Offset(w * 0.32f, h * 0.36f), Offset(w * 0.48f, h * 0.36f), strokeWidth = 2f, cap = StrokeCap.Round)
                    drawCircle(iconColor, radius = w * 0.08f, center = Offset(w * 0.86f, h * 0.62f))
                }
                TopSensorIcon.EGT -> {
                    val flame = Path().apply {
                        moveTo(w * 0.52f, h * 0.10f)
                        cubicTo(w * 0.85f, h * 0.38f, w * 0.86f, h * 0.86f, w * 0.50f, h * 0.90f)
                        cubicTo(w * 0.16f, h * 0.86f, w * 0.18f, h * 0.44f, w * 0.42f, h * 0.28f)
                        cubicTo(w * 0.40f, h * 0.44f, w * 0.52f, h * 0.46f, w * 0.52f, h * 0.10f)
                        close()
                    }
                    drawPath(flame, iconColor)
                }
                TopSensorIcon.ATF -> {
                    val c = Offset(w * 0.50f, h * 0.50f)
                    val rInner = w * 0.14f
                    val rBody = w * 0.29f
                    val rOuter = w * 0.45f
                    drawCircle(iconColor, radius = rBody, center = c, style = Stroke(width = 2.4f))
                    drawCircle(iconColor, radius = rInner, center = c, style = Stroke(width = 1.4f))
                    for (deg in 0 until 360 step 45) {
                        val rad = Math.toRadians(deg.toDouble())
                        val p1 = Offset(c.x + (cos(rad) * rBody).toFloat(), c.y + (sin(rad) * rBody).toFloat())
                        val p2 = Offset(c.x + (cos(rad) * rOuter).toFloat(), c.y + (sin(rad) * rOuter).toFloat())
                        drawLine(iconColor, p1, p2, strokeWidth = 2.6f, cap = StrokeCap.Butt)
                    }
                }
                TopSensorIcon.BATTERY -> {
                    drawRoundRect(
                        color = iconColor,
                        topLeft = Offset(w * 0.12f, h * 0.28f),
                        size = Size(w * 0.76f, h * 0.56f),
                        cornerRadius = CornerRadius(3f, 3f),
                        style = Stroke(width = 1.8f)
                    )
                    drawRect(iconColor, topLeft = Offset(w * 0.24f, h * 0.16f), size = Size(w * 0.16f, h * 0.12f))
                    drawRect(iconColor, topLeft = Offset(w * 0.60f, h * 0.16f), size = Size(w * 0.16f, h * 0.12f))
                    drawLine(iconColor, Offset(w * 0.62f, h * 0.56f), Offset(w * 0.76f, h * 0.56f), strokeWidth = 1.8f)
                    drawLine(iconColor, Offset(w * 0.69f, h * 0.49f), Offset(w * 0.69f, h * 0.63f), strokeWidth = 1.8f)
                }
                else -> {}
            }
        }
        Text(
            value,
            color = if (warn) Color(0xFFFCA5A5) else Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}


