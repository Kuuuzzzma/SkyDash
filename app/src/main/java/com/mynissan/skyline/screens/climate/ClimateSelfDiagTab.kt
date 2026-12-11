package com.mynissan.skyline.screens.climate

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.mynissan.skyline.rememberAppAccentColor
import com.mynissan.skyline.rememberAppBorderColor

@Composable
internal fun ClimateSelfDiagTab(profile: CarProfile) {
    // Подвкладка 2: Пошаговая самодиагностика штатного блока климата и таблица кодов
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier
                .weight(1.1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, rememberAppBorderColor(), RoundedCornerShape(12.dp))
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                "ЗАПУСК САМОДИАГНОСТИКИ С ПАНЕЛИ (${profile.chassis})",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Black
            )
            Text(
                "1. Включите зажигание в положение ON (двигатель не заводить).\n" +
                        "2. В течение 10 секунд нажмите и удерживайте кнопку OFF на блоке климата не менее 5 секунд.\n" +
                        "3. На дисплее загорятся все сегменты (Шаг 1), затем появятся двузначные коды датчиков (Шаг 2).\n" +
                        "4. Нажатием кнопки выбора обдува (MODE) можно прогнать все сервоприводы заслонок и проверить их ход.\n" +
                        "5. Для выхода нажмите кнопку AUTO или выключите зажигание.",
                color = Color(0xFFCBD5E1),
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, rememberAppBorderColor(), RoundedCornerShape(12.dp))
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                "РАСШИФРОВКА КОДОВ КЛИМАТА NISSAN",
                color = Color(0xFF94A3B8),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Black
            )
            val codes = listOf(
                "20" to "Неисправностей не обнаружено (система исправна)",
                "21" to "Датчик температуры воздуха в салоне (обрыв / КЗ)",
                "22" to "Датчик наружной температуры (перед радиатором)",
                "24" to "Датчик температуры испарителя (риск обмерзания / утечки)",
                "25" to "Датчик солнечной радиации (на торпедо у лобового)",
                "26" to "Датчик положения заслонки смешивания воздуха (Air Mix)",
                "27" to "Датчик температуры охлаждающей жидкости на климат"
            )
            codes.forEach { (code, desc) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color(0xFF0F172A))
                        .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(7.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        code,
                        color = if (code == "20") Color(0xFF4ADE80) else rememberAppAccentColor(),
                        fontWeight = FontWeight.Black,
                        fontSize = 12.sp
                    )
                    Text(desc, color = Color(0xFFCBD5E1), fontSize = 11.sp, lineHeight = 14.sp)
                }
            }
        }
    }
}
