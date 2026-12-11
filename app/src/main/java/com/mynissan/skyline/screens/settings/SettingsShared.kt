package com.mynissan.skyline.screens.settings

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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun SettingsOutlineBtn(
    text: String,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val activeCol = if (danger) Color(0xFFEF4444) else accent
    val borderCol = when {
        active -> activeCol
        danger -> Color(0xFF7F1D1D)
        else -> Color(0xFF334155)
    }
    val textCol = when {
        active -> Color.White
        danger -> Color(0xFFFCA5A5)
        else -> Color(0xFFCBD5E1)
    }
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) activeCol.copy(alpha = 0.16f) else Color(0xFF0F172A))
            .border(if (active) 1.5.dp else 1.dp, borderCol, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textCol,
            fontSize = 10.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun CompactToggleSwitch(
    checked: Boolean,
    accent: Color
) {
    Box(
        Modifier
            .width(34.dp)
            .height(18.dp)
            .clip(CircleShape)
            .background(if (checked) accent else Color(0xFF1E293B))
            .border(1.dp, if (checked) accent else Color(0xFF475569), CircleShape)
            .padding(2.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(if (checked) Color.White else Color(0xFF94A3B8))
        )
    }
}

@Composable
internal fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    onToggle: (Boolean) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF0F172A))
            .border(1.dp, if (checked) accent.copy(alpha = 0.6f) else Color(0xFF1E293B), RoundedCornerShape(8.dp))
            .clickable { onToggle(!checked) }
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) {
                Text(subtitle, color = Color(0xFF94A3B8), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        CompactToggleSwitch(checked = checked, accent = accent)
    }
}
