package com.mynissan.skyline.screens.settings

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.mynissan.skyline.AppSettingsStore
import com.mynissan.skyline.CarProfileStore
import com.mynissan.skyline.ConsultManager
import com.mynissan.skyline.ConsultDebugLog
import com.mynissan.skyline.RbTelemetry
import kotlinx.coroutines.launch

// Подвкладка «Приложение» в настройках.
// Левый столбец: работа в фоне, включение при запуске, открытие при запуске.
// Правый столбец: проверка обновлений GitHub + кнопка «скачать и установить».
@Composable
internal fun ColumnScope.SettingsAppTab(
    ctx: Context,
    d: RbTelemetry,
    accentColor: Color,
    panelBorderColor: Color,
    onStatusBanner: (String) -> Unit
) {
    val runInBackground by AppSettingsStore.runInBackground.collectAsState()
    val startOnIgnition by AppSettingsStore.startOnIgnition.collectAsState()
    val openOnIgnition by AppSettingsStore.openOnIgnition.collectAsState()
    val updateStatus by AppSettingsStore.updateStatus.collectAsState()
    val updateAvailable by AppSettingsStore.updateAvailable.collectAsState()
    val latestVersion by AppSettingsStore.latestVersion.collectAsState()
    val checkingUpdate by AppSettingsStore.checkingUpdate.collectAsState()
    val scope = rememberCoroutineScope()

    var installNote by remember { mutableStateOf("") }

    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Левый столбец: фоновая работа и автозапуск
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                .padding(10.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "РАБОТА ПРИЛОЖЕНИЯ",
                color = Color(0xFF94A3B8),
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.6.sp
            )
            SettingsSwitchRow(
                title = "Работать в фоне",
                subtitle = "Приложение можно закрыть — связь с ЭБУ сохранится",
                checked = runInBackground,
                accent = accentColor
            ) { AppSettingsStore.setRunInBackground(ctx, it) }

            SettingsSwitchRow(
                title = "Включение при запуске",
                subtitle = "Стартует фоном при заведении авто, окно не открывается",
                checked = startOnIgnition,
                accent = accentColor
            ) { AppSettingsStore.setStartOnIgnition(ctx, it) }

            SettingsSwitchRow(
                title = "Открывать приложение при запуске",
                subtitle = "Автоматически открывает окно при заведении авто",
                checked = openOnIgnition,
                accent = accentColor
            ) { AppSettingsStore.setOpenOnIgnition(ctx, it) }

            Text(
                "Включение при запуске и открытие при запуске — взаимоисключающие режимы: включение одного выключает другой. «Включение при запуске» стартует службу связи без окна (по событию зажигания), «Открытие» — открывает приложение на экране.",
                color = Color(0xFF64748B),
                fontSize = 9.5.sp,
                lineHeight = 13.sp
            )
        }

        // Правый столбец: обновления
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                .padding(10.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "ОБНОВЛЕНИЯ ПРИЛОЖЕНИЯ",
                color = Color(0xFF94A3B8),
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.6.sp
            )
            Text(
                "Текущая версия: ${AppSettingsStore.currentVersionName(ctx).ifBlank { "1.0.1" }}",
                color = Color(0xFFCBD5E1),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (updateStatus.isNotBlank()) {
                Text(
                    updateStatus,
                    color = if (updateAvailable) Color(0xFFFBBF24) else Color(0xFF4ADE80),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (installNote.isNotBlank()) {
                Text(installNote, color = Color(0xFFCBD5E1), fontSize = 10.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingsOutlineBtn(
                    text = if (checkingUpdate) "ПРОВЕРКА..." else "ПРОВЕРИТЬ ОБНОВЛЕНИЯ",
                    active = checkingUpdate,
                    accent = accentColor,
                    modifier = Modifier.weight(1f)
                ) {
                    AppSettingsStore.checkForUpdate(ctx)
                }
            }
            if (updateAvailable) {
                SettingsOutlineBtn(
                    text = "СКАЧАТЬ И УСТАНОВИТЬ v$latestVersion",
                    active = true,
                    accent = accentColor,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    scope.launch {
                        installNote = "Скачивание APK..."
                        val url = AppSettingsStore.updateUrl.value
                        val apk = AppSettingsStore.downloadApk(ctx, url, latestVersion)
                        if (apk != null) {
                            installNote = "Готово: ${apk.name}. Запуск установки..."
                            AppSettingsStore.installApk(ctx, apk)
                        } else {
                            installNote = "Ошибка скачивания. Откройте релизы вручную: " + AppSettingsStore.RELEASES_URL
                        }
                    }
                }
            }
            Text(
                "Источник релизов: github.com/Kuuuzzzma/SkyDash/releases",
                color = Color(0xFF64748B),
                fontSize = 9.sp
            )
        }
    }
}
