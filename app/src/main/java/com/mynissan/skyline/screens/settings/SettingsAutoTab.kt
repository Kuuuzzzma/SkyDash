package com.mynissan.skyline.screens.settings

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.mynissan.skyline.CarProfile
import com.mynissan.skyline.CarProfileStore
import com.mynissan.skyline.ConnectionMode
import com.mynissan.skyline.ConnectionStore
import com.mynissan.skyline.ConsultManager
import com.mynissan.skyline.ConsultTransport
import com.mynissan.skyline.MafType
import com.mynissan.skyline.ProtocolMode
import com.mynissan.skyline.RbTelemetry

@SuppressLint("MissingPermission")
private fun bondedBtDevices(context: Context): List<Pair<String, String>> {
    return runCatching {
        val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return emptyList()
        val adapter = mgr.adapter ?: return emptyList()
        // On Android 12+ BLUETOOTH_CONNECT is required; caller handles permission.
        adapter.bondedDevices?.map { (it.name ?: "BT") to it.address }?.sortedBy { it.first.lowercase() } ?: emptyList()
    }.getOrDefault(emptyList())
}

@Composable
internal fun ColumnScope.SettingsAutoTab(
    d: RbTelemetry,
    profile: CarProfile,
    ctx: Context,
    accentColor: Color,
    panelBorderColor: Color,
    selectedMaf: MafType,
    onStatusBanner: (String) -> Unit
) {
    val connCfg by ConnectionStore.config.collectAsState()
    var btDevices by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var showBtPicker by remember { mutableStateOf(false) }

    fun refreshBt() {
        btDevices = bondedBtDevices(ctx)
    }

    LaunchedEffect(Unit) { refreshBt() }

    // Локальное состояние выбора группы/модели (применяется сразу в профиль)
    var selGroup by remember { mutableStateOf(profile.modelGroup) }
    var selModel by remember { mutableStateOf(profile.modelName) }

    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Левая колонка: выбор марки/модели (по группам) + мотор/коробка
        Column(
            Modifier
                .weight(1.05f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                .padding(10.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("МАРКА / МОДЕЛЬ АВТО", color = Color(0xFF94A3B8), fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp)

            // Группы: Skyline / Laurel / Silvia / Cedric / Gloria / Stagea
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CarProfileStore.groups().forEach { g ->
                    val groupActive = selGroup == g
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (groupActive) accentColor.copy(alpha = 0.16f) else Color(0xFF0F172A))
                            .border(1.dp, if (groupActive) accentColor else Color(0xFF334155), RoundedCornerShape(8.dp))
                            .clickable {
                                selGroup = g
                                val first = CarProfileStore.modelsOf(g).firstOrNull()
                                if (first != null && CarProfileStore.modelsOf(g).none { it.model == selModel }) {
                                    selModel = first.model
                                    CarProfileStore.save(ctx, profile.copy(modelGroup = g, modelName = first.model, chassis = first.chassis, engine = first.engines.first(), gearbox = first.gearboxes.first()))
                                    onStatusBanner("Модель: ${first.model}")
                                } else {
                                    CarProfileStore.save(ctx, profile.copy(modelGroup = g))
                                }
                            }
                            .padding(horizontal = 9.dp, vertical = 6.dp)
                    ) {
                        Text(g, color = if (groupActive) Color.White else Color(0xFFCBD5E1), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    if (groupActive) {
                        // Развернуть модели группы
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF0A0E16))
                                .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(8.dp))
                                .padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            CarProfileStore.modelsOf(g).forEach { m ->
                                val modelActive = selModel == m.model
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (modelActive) accentColor.copy(alpha = 0.25f) else Color(0xFF111827))
                                        .border(1.dp, if (modelActive) accentColor else Color(0xFF334155), RoundedCornerShape(6.dp))
                                        .clickable {
                                            selModel = m.model
                                            CarProfileStore.save(ctx, profile.copy(modelGroup = g, modelName = m.model, chassis = m.chassis, engine = m.engines.first(), gearbox = m.gearboxes.first()))
                                            onStatusBanner("Модель: ${m.model} (${m.chassis})")
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Text(m.model, color = if (modelActive) Color.White else Color(0xFFCBD5E1), fontSize = 10.5.sp, fontWeight = if (modelActive) FontWeight.Bold else FontWeight.Medium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }

            Text("Статус: ${d.statusText}", color = accentColor, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)

            Text("Двигатель (штатные для модели):", color = Color(0xFFCBD5E1), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val spec = CarProfileStore.specFor(selModel)
                val engines = spec?.engines ?: listOf(profile.engine)
                engines.forEach { eng ->
                    SettingsOutlineBtn(text = eng, active = profile.engine == eng, accent = accentColor, modifier = Modifier.fillMaxWidth()) {
                        CarProfileStore.save(ctx, profile.copy(engine = eng)); onStatusBanner("Двигатель: $eng")
                    }
                }
            }

            Text("Коробка передач (для модели):", color = Color(0xFFCBD5E1), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val spec = CarProfileStore.specFor(selModel)
                val gearboxes = spec?.gearboxes ?: listOf(profile.gearbox)
                gearboxes.forEach { gb ->
                    SettingsOutlineBtn(text = gb, active = profile.gearbox == gb, accent = accentColor, modifier = Modifier.fillMaxWidth()) {
                        CarProfileStore.save(ctx, profile.copy(gearbox = gb)); onStatusBanner("КПП: $gb")
                    }
                }
            }
        }

        // Правая колонка: опции оборудования + подключение + MAF + действия
        Column(
            Modifier
                .weight(0.95f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                .padding(10.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("ОБОРУДОВАНИЕ АВТО", color = Color(0xFF94A3B8), fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp)
            SettingsSwitchRow("Внешний маслокулер", "Учитывать в расчёте температуры масла", profile.hasOilCooler, accentColor) { CarProfileStore.setOilCooler(ctx, it) }
            SettingsSwitchRow("Задняя рейка HICAS", "Опрос блока 0xE4 (Super HICAS)", profile.hasRearHicas, accentColor) { CarProfileStore.setHasHicas(ctx, it) }
            SettingsSwitchRow("Полный привод (ATTESA E-TS)", "Опрос блока 0xE3 (GT-R / GTS4)", profile.hasAttesa, accentColor) { CarProfileStore.setHasAttesa(ctx, it) }
            SettingsSwitchRow("ABS", "Блок ABS 0xE1 в меню ошибок", profile.hasAbs, accentColor) { CarProfileStore.setHasAbs(ctx, it) }

            Spacer(Modifier.height(2.dp))
            Text("ПОДКЛЮЧЕНИЕ / ПРОТОКОЛ", color = Color(0xFF94A3B8), fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp)

            Text("Канал связи:", color = Color(0xFFCBD5E1), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ConnectionMode.entries.forEach { mode ->
                    SettingsOutlineBtn(
                        text = mode.title,
                        active = connCfg.mode == mode,
                        accent = accentColor,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ConnectionStore.setMode(ctx, mode)
                        onStatusBanner("Канал: ${mode.title}")
                        ConsultTransport.reconnect()
                    }
                }
            }

            if (connCfg.mode == ConnectionMode.BLUETOOTH_ONLY || connCfg.mode == ConnectionMode.AUTO) {
                val btLabel = if (connCfg.btDeviceMac.isNotBlank()) "${connCfg.btDeviceName.ifBlank { "BT" }} (${connCfg.btDeviceMac})" else "Не выбрано"
                Text("Bluetooth SPP (ELM327 / HC-05 / ESP32):", color = Color(0xFFCBD5E1), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                Text("Устройство: $btLabel", color = Color.White, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsOutlineBtn("Выбрать устройство", false, accentColor, Modifier.weight(1f)) {
                        refreshBt(); showBtPicker = !showBtPicker
                    }
                    SettingsOutlineBtn("Обновить", false, accentColor, Modifier.weight(0.55f)) {
                        refreshBt(); onStatusBanner("Список Bluetooth обновлён (${btDevices.size})")
                    }
                }
                if (showBtPicker) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0F172A))
                            .border(1.dp, Color(0xFF334155), RoundedCornerShape(8.dp))
                            .padding(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (btDevices.isEmpty()) {
                            Text(
                                "Нет сопряжённых устройств. Сопрягите ELM327/HC-05 в настройках Android (Bluetooth), затем нажмите «Обновить».",
                                color = Color(0xFFFBBF24),
                                fontSize = 10.sp
                            )
                        } else {
                            btDevices.forEach { (name, mac) ->
                                val active = connCfg.btDeviceMac.equals(mac, ignoreCase = true)
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (active) accentColor.copy(alpha = 0.25f) else Color(0xFF111827))
                                        .border(1.dp, if (active) accentColor else Color(0xFF334155), RoundedCornerShape(6.dp))
                                        .clickable {
                                            ConnectionStore.setBtDevice(ctx, name, mac)
                                            showBtPicker = false
                                            onStatusBanner("Bluetooth: $name ($mac)")
                                            ConsultTransport.reconnect()
                                        }
                                        .padding(horizontal = 8.dp, vertical = 7.dp)
                                ) {
                                    Column {
                                        Text(name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        Text(mac, color = Color(0xFF94A3B8), fontSize = 9.sp)
                                    }
                                }
                            }
                        }
                        if (Build.VERSION.SDK_INT >= 31) {
                            Text("Android 12+: требуется разрешение «Устройства поблизости / Bluetooth».", color = Color(0xFF64748B), fontSize = 9.sp)
                        }
                    }
                }
            }

            Text("Протокол:", color = Color(0xFFCBD5E1), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ProtocolMode.entries.forEach { pm ->
                    SettingsOutlineBtn(
                        text = pm.title,
                        active = connCfg.protocol == pm,
                        accent = accentColor,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ConnectionStore.setProtocol(ctx, pm)
                        onStatusBanner("Протокол: ${pm.title}")
                        ConsultTransport.reconnect()
                    }
                }
            }

            Spacer(Modifier.height(2.dp))
            Text("MAF (калибровка):", color = Color(0xFFCBD5E1), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                MafType.entries.forEach { maf ->
                    SettingsOutlineBtn(text = maf.title, active = selectedMaf == maf, accent = accentColor, modifier = Modifier.weight(1f)) {
                        ConsultManager.selectedMaf.value = maf
                        onStatusBanner("MAF: ${maf.title}")
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsOutlineBtn("Переподключить", false, accentColor, Modifier.weight(1f)) {
                    ConsultTransport.reconnect()
                    onStatusBanner("Переподключение...")
                }
                SettingsOutlineBtn(if (d.demoMode) "Выкл. DEMO" else "Вкл. DEMO", d.demoMode, accentColor, Modifier.weight(1f)) {
                    ConsultManager.toggleDemo()
                    onStatusBanner(if (ConsultManager.isDemo) "DEMO включён" else "DEMO выключен")
                }
            }
        }
    }
}
