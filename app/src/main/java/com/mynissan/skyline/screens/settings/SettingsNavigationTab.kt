package com.mynissan.skyline.screens.settings

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynissan.skyline.DashLayoutStore
import com.mynissan.skyline.NismoTab

@Composable
internal fun ColumnScope.SettingsNavigationTab(
    ctx: Context,
    accentColor: Color,
    panelBorderColor: Color,
    hiddenTabs: Set<String>
) {
// Подвкладка 3: Навигация
                val configurableTabs = remember {
                    NismoTab.entries.filter { it != NismoTab.DASH && it != NismoTab.SETTINGS }
                }
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF161B26))
                        .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "НАСТРОЙКА ПУНКТОВ БОКОВОГО МЕНЮ (ПРИБОРЫ И НАСТРОЙКИ ВСЕГДА АКТИВНЫ)",
                        color = Color(0xFF94A3B8),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black
                    )
                    val leftCol = configurableTabs.take((configurableTabs.size + 1) / 2)
                    val rightCol = configurableTabs.drop((configurableTabs.size + 1) / 2)
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(
                            Modifier.weight(1f).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            leftCol.forEach { tab ->
                                val isVisible = !hiddenTabs.contains(tab.name)
                                SettingsSwitchRow(
                                    title = "Вкладка «${tab.title}»",
                                    subtitle = if (isVisible) "Отображается в меню" else "Скрыта из меню",
                                    checked = isVisible,
                                    accent = accentColor
                                ) {
                                    DashLayoutStore.toggleTabVisibility(ctx, tab.name)
                                }
                            }
                        }
                        Column(
                            Modifier.weight(1f).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rightCol.forEach { tab ->
                                val isVisible = !hiddenTabs.contains(tab.name)
                                SettingsSwitchRow(
                                    title = "Вкладка «${tab.title}»",
                                    subtitle = if (isVisible) "Отображается в меню" else "Скрыта из меню",
                                    checked = isVisible,
                                    accent = accentColor
                                ) {
                                    DashLayoutStore.toggleTabVisibility(ctx, tab.name)
                                }
                            }
                        }
                    }
                }
}
