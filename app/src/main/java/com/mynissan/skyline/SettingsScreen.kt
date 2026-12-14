package com.mynissan.skyline

import android.speech.tts.TextToSpeech
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynissan.skyline.screens.settings.SettingsAppTab
import com.mynissan.skyline.screens.settings.SettingsAppearanceTab
import com.mynissan.skyline.screens.settings.SettingsAutoTab
import com.mynissan.skyline.screens.settings.SettingsNavigationTab
import com.mynissan.skyline.screens.settings.SettingsOutlineBtn
import com.mynissan.skyline.screens.settings.SettingsVoiceTab
import java.util.Locale

@Composable
fun SettingsTabScreen(d: RbTelemetry, profile: CarProfile) {
    val ctx = LocalContext.current
    val selectedMaf by ConsultManager.selectedMaf.collectAsState()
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

    // 5 подвкладок: общие авто, оформление, навигация, сигналы/пороги, приложение
    var subTab by remember { mutableIntStateOf(0) }
    var statusBanner by remember { mutableStateOf("") }

    var ttsEngine by remember { mutableStateOf(null as TextToSpeech?) }
    DisposableEffect(ctx) {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                instance?.language = Locale("ru", "RU")
            }
        }
        ttsEngine = instance
        onDispose {
            instance?.stop()
            instance?.shutdown()
        }
    }

    fun speakPreview(styleIdx: Int) {
        val engine = ttsEngine ?: return
        when (styleIdx) {
            0 -> {
                engine.setPitch(0.84f)
                engine.setSpeechRate(0.90f)
            }
            1 -> {
                engine.setPitch(1.0f)
                engine.setSpeechRate(1.0f)
            }
            else -> {
                engine.setPitch(1.06f)
                engine.setSpeechRate(1.12f)
            }
        }
        engine.speak(
            "Проверка. Голосовой помощник готов к работе, все системы в норме.",
            TextToSpeech.QUEUE_FLUSH,
            null,
            "voice_test"
        )
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Верхняя панель из 5 вкладок и строка уведомлений под ней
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
            SettingsOutlineBtn("ОБЩИЕ АВТО", subTab == 0, accentColor, Modifier.weight(1f)) { subTab = 0 }
            SettingsOutlineBtn("ОФОРМЛЕНИЕ И ЗВУК", subTab == 1, accentColor, Modifier.weight(1.15f)) { subTab = 1 }
            SettingsOutlineBtn("НАВИГАЦИЯ", subTab == 2, accentColor, Modifier.weight(0.95f)) { subTab = 2 }
            SettingsOutlineBtn("СИГНАЛЫ И ПОРОГИ", subTab == 3, accentColor, Modifier.weight(1.1f)) { subTab = 3 }
            SettingsOutlineBtn("ПРИЛОЖЕНИЕ", subTab == 4, accentColor, Modifier.weight(1.0f)) { subTab = 4 }
        }

        if (statusBanner.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF0F172A))
                    .border(1.dp, panelBorderColor, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(statusBanner, color = accentColor, fontSize = 11.sp, modifier = Modifier.weight(1f))
                Text(
                    "?",
                    color = Color(0xFF94A3B8),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { statusBanner = "" }.padding(horizontal = 4.dp)
                )
            }
        }

        when (subTab) {
            0 -> {
                SettingsAutoTab(
                    d = d,
                    profile = profile,
                    ctx = ctx,
                    accentColor = accentColor,
                    panelBorderColor = panelBorderColor,
                    selectedMaf = selectedMaf,
                    onStatusBanner = { statusBanner = it }
                )
            }
            1 -> {
                SettingsAppearanceTab(
                    ctx = ctx,
                    accentColor = accentColor,
                    panelBorderColor = panelBorderColor,
                    accentHex = accentHex,
                    borderHex = borderHex,
                    keepScreenOn = keepScreenOn,
                    uiScale = uiScale,
                    onStatusBanner = { statusBanner = it }
                )
            }
            2 -> {
                SettingsNavigationTab(
                    ctx = ctx,
                    accentColor = accentColor,
                    panelBorderColor = panelBorderColor,
                    hiddenTabs = hiddenTabs
                )
            }
            3 -> {
                SettingsVoiceTab(
                    ctx = ctx,
                    profile = profile,
                    accentColor = accentColor,
                    panelBorderColor = panelBorderColor,
                    voiceStyle = voiceStyle,
                    warnCoolant = warnCoolant,
                    warnOil = warnOil,
                    warnKnock = warnKnock,
                    onSpeakPreview = { speakPreview(it) },
                    onStatusBanner = { statusBanner = it }
                )
            }
            else -> {
                SettingsAppTab(
                    ctx = ctx,
                    d = d,
                    accentColor = accentColor,
                    panelBorderColor = panelBorderColor,
                    onStatusBanner = { statusBanner = it }
                )
            }
        }
    }
}
