package com.mynissan.skyline

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynissan.skyline.screens.climate.ClimateHelpItem
import com.mynissan.skyline.screens.climate.ClimateOutlineBtn
import com.mynissan.skyline.screens.climate.ClimateRefrigerantTab
import com.mynissan.skyline.screens.climate.ClimateSelfDiagTab
import com.mynissan.skyline.screens.climate.evaluateRefrigerantHealth
import kotlinx.coroutines.launch

@Composable
fun ClimateTabScreen(d: RbTelemetry, profile: CarProfile) {
    val scope = rememberCoroutineScope()
    val clim by ConsultManager.climateState.collectAsState()
    var subTab by remember { mutableIntStateOf(0) }
    var helpInfo by remember { mutableStateOf(null as ClimateHelpItem?) }

    LaunchedEffect(Unit) {
        if (!clim.probed) {
            ConsultManager.probeClimateControl()
        }
    }

    helpInfo?.let { info ->
        AlertDialog(
            onDismissRequest = { helpInfo = null },
            containerColor = Color(0xFF161B26),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFE2E8F0),
            title = {
                Text(info.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
            },
            text = {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0F172A))
                            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(8.dp))
                            .padding(8.dp)
                    ) {
                        Text(info.subtitle, color = rememberAppAccentColor(), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(info.body, fontSize = 12.sp, lineHeight = 16.sp, color = Color(0xFFCBD5E1))
                }
            },
            confirmButton = {
                ClimateOutlineBtn("ПОНЯТНО", active = true) { helpInfo = null }
            }
        )
    }

    val diag = remember(d, clim) { evaluateRefrigerantHealth(d, clim) }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Верхняя панель подвкладок в спокойном контурном стиле
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, rememberAppBorderColor(), RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ClimateOutlineBtn("КОНТРОЛЬ ФРЕОНА И ДАТЧИКИ (0xDC)", subTab == 0, Modifier.weight(1f)) { subTab = 0 }
            ClimateOutlineBtn("САМОДИАГНОСТИКА И КОДЫ КЛИМАТА", subTab == 1, Modifier.weight(1f)) { subTab = 1 }
            ClimateOutlineBtn("ОБНОВИТЬ 0xDC", false) {
                scope.launch { ConsultManager.probeClimateControl() }
            }
        }

        when (subTab) {
            0 -> ClimateRefrigerantTab(
                d = d,
                clim = clim,
                diag = diag,
                onShowHelp = { helpInfo = it }
            )
            1 -> ClimateSelfDiagTab(profile = profile)
        }
    }
}
