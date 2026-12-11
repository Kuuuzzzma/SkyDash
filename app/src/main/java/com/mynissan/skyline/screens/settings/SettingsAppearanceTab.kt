package com.mynissan.skyline.screens.settings

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
import com.mynissan.skyline.DashLayoutStore
import kotlin.math.abs
import kotlin.math.roundToInt

private data class ColorThemePreset(
    val name: String,
    val accentHex: Long,
    val borderHex: Long
)

@Composable
internal fun ColumnScope.SettingsAppearanceTab(
    ctx: Context,
    accentColor: Color,
    panelBorderColor: Color,
    accentHex: Long,
    borderHex: Long,
    keepScreenOn: Boolean,
    uiScale: Float,
    onStatusBanner: (String) -> Unit
) {
// Подвкладка 2: Оформление и экран
                val themes = listOf(
                    ColorThemePreset("Skyline Blue", 0xFF38BDF8L, 0xFF283044L),
                    ColorThemePreset("Nismo Red", 0xFFE11D48L, 0xFF4C1D24L),
                    ColorThemePreset("Emerald Track", 0xFF22C55EL, 0xFF1E3A2FL),
                    ColorThemePreset("Amber Classic", 0xFFFBBF24L, 0xFF423315L),
                    ColorThemePreset("Stealth White", 0xFFE2E8F0L, 0xFF334155L)
                )
                val accentPalette = listOf(0xFF38BDF8L, 0xFFE11D48L, 0xFF22C55EL, 0xFFFBBF24L, 0xFFC084FCL, 0xFFE2E8F0L)
                val borderPalette = listOf(0xFF283044L, 0xFF38BDF8L, 0xFFE11D48L, 0xFF22C55EL, 0xFFFBBF24L, 0xFF64748BL)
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
                                "ЭКРАН И МАСШТАБ ТЕКСТА",
                                color = Color(0xFF94A3B8),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.6.sp
                            )
                            SettingsSwitchRow(
                                title = "Не гасить экран (Keep Screen On)",
                                subtitle = "Экран не засыпает, пока открыто приложение",
                                checked = keepScreenOn,
                                accent = accentColor
                            ) {
                                DashLayoutStore.setKeepScreenOn(ctx, it)
                                onStatusBanner(if (it) "Постоянная подсветка экрана включена" else "Автоотключение экрана по таймеру системы")
                            }
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0F172A))
                                    .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(8.dp))
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Размер текста и элементов:", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, softWrap = false)
                                    Text("${(uiScale * 100).roundToInt()}%", color = accentColor, fontSize = 12.sp, fontWeight = FontWeight.Black)
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SettingsOutlineBtn("- 5%", false, accentColor, Modifier.weight(1f)) {
                                        DashLayoutStore.changeUiScale(ctx, -0.05f)
                                    }
                                    SettingsOutlineBtn("100% (ШТАТ)", abs(uiScale - 1.0f) < 0.01f, accentColor, Modifier.weight(1.2f)) {
                                        DashLayoutStore.changeUiScale(ctx, 1.0f - uiScale)
                                    }
                                    SettingsOutlineBtn("+ 5%", false, accentColor, Modifier.weight(1f)) {
                                        DashLayoutStore.changeUiScale(ctx, 0.05f)
                                    }
                                }
                            }
                        }
                        SettingsOutlineBtn(
                            text = "СБРОСИТЬ ОФОРМЛЕНИЕ ПО УМОЛЧАНИЮ",
                            active = false,
                            accent = accentColor,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            DashLayoutStore.resetThemeToDefault(ctx)
                            onStatusBanner("Цветовая гамма и масштаб возвращены к штатным")
                        }
                    }
                    Column(
                        Modifier
                            .weight(1.1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF161B26))
                            .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "ЦВЕТОВАЯ ГАММА ПРИЛОЖЕНИЯ",
                                color = Color(0xFF94A3B8),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.6.sp
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                themes.forEach { preset ->
                                    val isCur = accentHex == preset.accentHex && borderHex == preset.borderHex
                                    SettingsOutlineBtn(
                                        text = preset.name,
                                        active = isCur,
                                        accent = Color(preset.accentHex),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        DashLayoutStore.setAccentColor(ctx, preset.accentHex)
                                        DashLayoutStore.setBorderColor(ctx, preset.borderHex)
                                    }
                                }
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Цвет подсветки (акцента):", color = Color(0xFFCBD5E1), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                accentPalette.forEach { hex ->
                                    val col = Color(hex)
                                    val sel = accentHex == hex
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .height(26.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(if (sel) col.copy(alpha = 0.25f) else Color(0xFF0F172A))
                                            .border(if (sel) 2.dp else 1.dp, if (sel) col else Color(0xFF334155), RoundedCornerShape(7.dp))
                                            .clickable { DashLayoutStore.setAccentColor(ctx, hex) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(Modifier.size(12.dp).clip(CircleShape).background(col))
                                    }
                                }
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Цвет обрамления (рамок) полей:", color = Color(0xFFCBD5E1), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                borderPalette.forEach { hex ->
                                    val col = Color(hex)
                                    val sel = borderHex == hex
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .height(26.dp)
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(if (sel) col.copy(alpha = 0.25f) else Color(0xFF0F172A))
                                            .border(if (sel) 2.dp else 1.dp, col, RoundedCornerShape(7.dp))
                                            .clickable { DashLayoutStore.setBorderColor(ctx, hex) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(Modifier.size(12.dp).clip(CircleShape).border(2.dp, col, CircleShape))
                                    }
                                }
                            }
                        }
                    }
                }
}
