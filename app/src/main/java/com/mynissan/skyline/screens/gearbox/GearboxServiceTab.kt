package com.mynissan.skyline.screens.gearbox

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mynissan.skyline.rememberAppBorderColor

@Composable
internal fun GearboxServiceTab(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161B26))
                .border(1.dp, rememberAppBorderColor(), RoundedCornerShape(12.dp))
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                "ПРАВИЛЬНАЯ ПРОВЕРКА УРОВНЯ И ЗАМЕНА ATF",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Black
            )
            Text(
                "• Допуск жидкости: Nissan Matic Fluid D (для 4AT RE4R01A / RE4R03A) или Matic J (для 5AT) / AISIN ATF AFW+.\n" +
                        "• Прогрейте АКПП в поездке до 60–75 °C (контролируйте по датчику ATF на соседней вкладке).\n" +
                        "• Остановитесь на ровной площадке, не глуша мотор пройдитесь селектором по всем положениям P → R → N → D → 2 → 1 с задержкой 2–3 сек на каждом и верните в P.\n" +
                        "• На заведённом двигателе достаньте щуп АКПП: уровень должен находиться строго в зоне HOT.",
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
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                "САМОДИАГНОСТИКА АКПП ПО ЛАМПЕ POWER / A/T CHECK",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Black
            )
            Text(
                "1. Прогрейте мотор и коробку, выключите зажигание. Селектор в P, кнопка O/D включена.\n" +
                        "2. Переведите селектор в D, включите зажигание (не заводить) и подождите 2 секунды.\n" +
                        "3. Выключите зажигание, переведите селектор в 2, включите зажигание.\n" +
                        "4. Переведите селектор в 1, включите O/D OFF и выжмите педаль газа до упора — лампа POWER начнёт вымаргивать коды (1 длинная стартовая вспышка + 10 коротких импульсов по датчикам).",
                color = Color(0xFFCBD5E1),
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }
    }
}
