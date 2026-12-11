package com.mynissan.skyline.screens.settings

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynissan.skyline.CarProfile
import com.mynissan.skyline.CarProfileStore
import com.mynissan.skyline.DashLayoutStore

@Composable
internal fun ColumnScope.SettingsVoiceTab(
    ctx: Context,
    profile: CarProfile,
    accentColor: Color,
    panelBorderColor: Color,
    voiceStyle: Int,
    warnCoolant: Int,
    warnOil: Int,
    warnKnock: Int,
    onSpeakPreview: (Int) -> Unit,
    onStatusBanner: (String) -> Unit
) {
// Подвкладка 4: Озвучка и тревоги
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF161B26))
                            .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "ГОЛОСОВОЙ ИНФОРМАТОР (TTS)",
                                color = Color(0xFF94A3B8),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.6.sp
                            )
                            SettingsSwitchRow(
                                title = "Голосовые оповещения",
                                subtitle = "Озвучивает перегрев ОЖ, масла и вспышки детонации",
                                checked = profile.voiceAlertsEnabled,
                                accent = accentColor
                            ) { CarProfileStore.setVoiceAlerts(ctx, it) }
                            Text("Характер и тембр голоса:", color = Color(0xFFCBD5E1), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            val voicePresets = listOf(
                                0 to "Мягкий бархатный",
                                1 to "Спокойный штатный",
                                2 to "Чёткий трековый"
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                voicePresets.forEach { (idx, label) ->
                                    SettingsOutlineBtn(
                                        text = label,
                                        active = voiceStyle == idx,
                                        accent = accentColor,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        DashLayoutStore.setVoiceStyle(ctx, idx)
                                        onSpeakPreview(idx)
                                    }
                                }
                            }
                        }
                        SettingsOutlineBtn(
                            text = "ПРОВЕРИТЬ ЗВУЧАНИЕ ГОЛОСА",
                            active = true,
                            accent = accentColor,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            onSpeakPreview(voiceStyle)
                        }
                    }
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF161B26))
                            .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "ПОРОГИ ТРЕВОГ И ПРЕДУПРЕЖДЕНИЙ",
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
                                    .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Перегрев ОЖ:", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, softWrap = false)
                                Text("$warnCoolant °C", color = accentColor, fontSize = 12.sp, fontWeight = FontWeight.Black)
                                SettingsOutlineBtn("-2°", false, accentColor) {
                                    DashLayoutStore.setWarnThresholds(ctx, warnCoolant - 2, warnOil, warnKnock)
                                }
                                SettingsOutlineBtn("+2°", false, accentColor) {
                                    DashLayoutStore.setWarnThresholds(ctx, warnCoolant + 2, warnOil, warnKnock)
                                }
                            }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0F172A))
                                    .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Перегрев масла:", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, softWrap = false)
                                Text("$warnOil °C", color = accentColor, fontSize = 12.sp, fontWeight = FontWeight.Black)
                                SettingsOutlineBtn("-5°", false, accentColor) {
                                    DashLayoutStore.setWarnThresholds(ctx, warnCoolant, warnOil - 5, warnKnock)
                                }
                                SettingsOutlineBtn("+5°", false, accentColor) {
                                    DashLayoutStore.setWarnThresholds(ctx, warnCoolant, warnOil + 5, warnKnock)
                                }
                            }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0F172A))
                                    .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Откат детонации:", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, softWrap = false)
                                Text("-$warnKnock°", color = accentColor, fontSize = 12.sp, fontWeight = FontWeight.Black)
                                SettingsOutlineBtn("-1°", false, accentColor) {
                                    DashLayoutStore.setWarnThresholds(ctx, warnCoolant, warnOil, warnKnock - 1)
                                }
                                SettingsOutlineBtn("+1°", false, accentColor) {
                                    DashLayoutStore.setWarnThresholds(ctx, warnCoolant, warnOil, warnKnock + 1)
                                }
                            }
                        }
                        SettingsOutlineBtn(
                            text = "СБРОСИТЬ ПОРОГИ В ШТАТ (100° / 115° / -3°)",
                            active = false,
                            accent = accentColor,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            DashLayoutStore.setWarnThresholds(ctx, 100, 115, 3)
                            onStatusBanner("Пороги предупреждений сброшены на заводские")
                        }
                    }
                }
}
