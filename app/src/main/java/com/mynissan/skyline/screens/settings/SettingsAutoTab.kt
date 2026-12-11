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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynissan.skyline.CarProfile
import com.mynissan.skyline.CarProfileStore
import com.mynissan.skyline.ConsultManager
import com.mynissan.skyline.MafType
import com.mynissan.skyline.RbTelemetry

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
                // Подвкладка 1: КОНФИГ АВТО (Кузов, мотор, КПП, оборудование, MAF, USB Consult и ДЕМО-режим)
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Левая колонка: Кузов, двигатель, трансмиссия и оборудование
                    Column(
                        Modifier
                            .weight(1.05f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF161B26))
                            .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                "КОНФИГУРАЦИЯ КУЗОВА И СИЛОВОГО АГРЕГАТА",
                                color = Color(0xFF94A3B8),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.5.sp
                            )

                            // Выбор кузова
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                listOf("R32", "R33", "R34", "C34 Stagea").forEach { ch ->
                                    SettingsOutlineBtn(
                                        text = ch,
                                        active = profile.chassis == ch,
                                        accent = accentColor,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        CarProfileStore.save(ctx, profile.copy(chassis = ch))
                                        onStatusBanner("Кузов обновлён: $ch")
                                    }
                                }
                            }

                            // Выбор двигателя
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                listOf("RB20DET", "RB25DET", "RB25DET NEO", "RB26DETT").forEach { eng ->
                                    SettingsOutlineBtn(
                                        text = eng,
                                        active = profile.engine == eng,
                                        accent = accentColor,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        CarProfileStore.save(ctx, profile.copy(engine = eng))
                                        onStatusBanner("Двигатель обновлён: $eng")
                                    }
                                }
                            }

                            // Выбор КПП
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                listOf("МКПП (5/6-ст)", "АКПП (RE4R01A)").forEach { gb ->
                                    SettingsOutlineBtn(
                                        text = gb,
                                        active = profile.gearbox == gb,
                                        accent = accentColor,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        CarProfileStore.save(ctx, profile.copy(gearbox = gb))
                                        onStatusBanner("Трансмиссия: $gb")
                                    }
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SettingsSwitchRow(
                                title = "Внешний маслокулер",
                                subtitle = "Учитывается при расчёте температуры масла",
                                checked = profile.hasOilCooler,
                                accent = accentColor
                            ) { CarProfileStore.setOilCooler(ctx, it) }

                            SettingsSwitchRow(
                                title = "Задняя рейка Super HICAS",
                                subtitle = "Активирует тесты и диагностику блока 0xE4",
                                checked = profile.hasHicas,
                                accent = accentColor
                            ) { CarProfileStore.setHasHicas(ctx, it) }

                            SettingsSwitchRow(
                                title = "Полный привод ATTESA E-TS",
                                subtitle = "Для версий GT-R и GTS-4 (блок 0xE3)",
                                checked = profile.hasAttesa,
                                accent = accentColor
                            ) { CarProfileStore.setHasAttesa(ctx, it) }
                        }
                    }

                    // Правая колонка: Расходомер MAF, связь USB Consult и рабочий ДЕМО-режим
                    Column(
                        Modifier
                            .weight(0.95f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF161B26))
                            .border(1.dp, panelBorderColor, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "РАСХОДОМЕР MAF И СВЯЗЬ С ЭБУ",
                                color = Color(0xFF94A3B8),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.5.sp
                            )
                            Text(
                                "Статус связи: ${d.statusText}",
                                color = accentColor,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text("Установленный расходомер воздуха (MAF):", color = Color(0xFFCBD5E1), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                MafType.entries.forEach { maf ->
                                    SettingsOutlineBtn(
                                        text = maf.title,
                                        active = selectedMaf == maf,
                                        accent = accentColor,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        ConsultManager.selectedMaf.value = maf
                                        onStatusBanner("Выбран расходомер: ${maf.title}")
                                    }
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SettingsOutlineBtn(
                                text = "ПЕРЕПОДКЛЮЧИТЬ USB",
                                active = false,
                                accent = accentColor,
                                modifier = Modifier.weight(1f)
                            ) {
                                ConsultManager.start(ctx)
                                onStatusBanner("Выполняется повторный поиск USB-адаптера...")
                            }
                            SettingsOutlineBtn(
                                text = if (d.demoMode) "ВЫКЛ. ДЕМО-РЕЖИМ" else "ВКЛ. ДЕМО-РЕЖИМ",
                                active = d.demoMode,
                                accent = accentColor,
                                modifier = Modifier.weight(1f)
                            ) {
                                ConsultManager.toggleDemo()
                                onStatusBanner(
                                    if (ConsultManager.isDemo) {
                                        "ДЕМО-РЕЖИМ ВКЛЮЧЁН: симуляция датчиков, АКПП, замеров и детонации"
                                    } else {
                                        "ДЕМО-РЕЖИМ ВЫКЛЮЧЕН"
                                    }
                                )
                            }
                        }
                    }
                }
}
