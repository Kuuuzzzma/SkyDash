package com.mynissan.skyline.screens.dtc

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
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
import com.mynissan.skyline.ConsultDtc
import com.mynissan.skyline.DtcGuide
import com.mynissan.skyline.KnockEvent
import com.mynissan.skyline.RbTelemetry
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal enum class DiagModuleTab(val title: String, val hexAddr: String, val desc: String) {
    ECU("ДВС (0xEF)", "0xEF", "Блок управления двигателем (ECCS). Контроль датчиков впрыска, зажигания, MAF, CAS и детонации."),
    TCU("АКПП (0xEA)", "0xEA", "Блок управления автоматической трансмиссией (RE4R01A / RE4R03A). Контроль соленоидов, ГДТ и датчика ATF."),
    ABS("ABS (0xE1)", "0xE1", "Антиблокировочная система тормозов. Контроль колёсных датчиков скорости, клапанов модулятора и реле насоса."),
    AWD("4WD (0xE3)", "0xE3", "Система полного привода ATTESA E-TS (GT-R / GTS-4). Контроль G-сенсоров, давления гидронасоса и муфты момента."),
    HICAS("HICAS (0xE4)", "0xE4", "Система подруливания задних колёс Super HICAS. Контроль датчика угла руля, скорости и заднего актуатора.");
}


internal fun buildModuleDtcGuide(code: String): DtcGuide = when (code) {
    "11" -> DtcGuide(
        summary = "Ошибка датчика положения распредвала / коленвала (CAS). ЭБУ не получает опорные импульсы 1° или 120°.",
        suspectParts = listOf("Оптический датчик CAS на впускном распредвале", "6-контактный разъём CAS и жгут проводов", "Шлицы привода распредвала"),
        repairSteps = listOf("Проверьте плотность посадки и чистоту 6-контактного разъёма датчика CAS.", "Осмотрите жгут проводов на обрыв или окисление.", "Проверьте целостность оптического диска внутри датчика.")
    )
    "12" -> DtcGuide(
        summary = "Обрыв или некорректный сигнал расходомера воздуха (MAF Sensor). Мотор уходит в аварийный режим (отсечка ~2400 об/мин).",
        suspectParts = listOf("Датчик массового расхода воздуха (MAF)", "3-контактный разъём MAF (частая причина — трещина пайки платы внутри корпуса MAF)", "Питание +12 В и сигнальная масса MAF"),
        repairSteps = listOf("Проверьте напряжение на сигнальном проводе MAF при включённом зажигании (норма 0.35–0.45 В).", "При необходимости пропаяйте контакты разъёма внутри корпуса MAF.", "Сбросьте ошибку и проверьте напряжение на прогретом ХХ (норма 1.00–1.20 В).")
    )
    "13" -> DtcGuide(
        summary = "Обрыв или короткое замыкание датчика температуры охлаждающей жидкости (ДТОЖ).",
        suspectParts = listOf("Двухконтактный датчик температуры ОЖ на верхнем патрубке ГБЦ", "Разъём датчика ОЖ (часто рассыхается от жара)"),
        repairSteps = listOf("Измерьте сопротивление датчика: при +20 °C должно быть ~2.1–2.9 кОм, при +80 °C ~0.30–0.33 кОм.", "Очистите контакты фишки от окислов.")
    )
    "21" -> DtcGuide(
        summary = "Отсутствует сигнал первичной цепи зажигания (пропуски искрообразования).",
        suspectParts = listOf("Коммутатор зажигания (Igniter)", "Катушки зажигания или коса катушек над клапанной крышкой"),
        repairSteps = listOf("Проверьте надёжность массы на корпусе коммутатора зажигания.", "Осмотрите косу катушек на перегрев, переломы и трещины изоляции.")
    )
    "34" -> DtcGuide(
        summary = "Обрыв цепи датчика детонации (Knock Sensor). ЭБУ переходит на безопасные поздние карты зажигания.",
        suspectParts = listOf("Датчик детонации на блоке цилиндров", "Экранированный провод датчика детонации и разъём под впускным коллектором"),
        repairSteps = listOf("Проверьте сопротивление между центральным контактом датчика и массой (норма 500–620 кОм).", "Осмотрите экранированный кабель датчика на обрыв.")
    )
    "43" -> DtcGuide(
        summary = "Сигнал датчика положения дроссельной заслонки (TPS) вышел за допустимые пределы.",
        suspectParts = listOf("Потенциометр дроссельной заслонки (TPS)", "Разъём датчика TPS"),
        repairSteps = listOf("Отрегулируйте положение датчика на закрытой заслонке до значения 0.44–0.48 В.", "Проверьте плавность роста напряжения при нажатии педали газа до 4.1–4.3 В.")
    )
    "AT-07" -> DtcGuide(
        summary = "Неисправность цепи соленоида блокировки гидротрансформатора (TCC Lock-Up) в АКПП.",
        suspectParts = listOf("Соленоид блокировки ГДТ в гидроблоке АКПП", "Разъём жгута АКПП на правой стороне коробки"),
        repairSteps = listOf("Проверьте сопротивление цепи соленоида блокировки (норма 10–15 Ом).", "Осмотрите разъём косы АКПП на наличие масла или окислов.")
    )
    "ABS-21" -> DtcGuide(
        summary = "Обрыв цепи или загрязнение гребёнки переднего правого колёсного датчика ABS.",
        suspectParts = listOf("Передний правый датчик ABS на ступице", "Проводка датчика в колёсной арке и зубчатый венец ШРУСа"),
        repairSteps = listOf("Измерьте сопротивление датчика ABS (норма 1.0–1.3 кОм).", "Очистите датчик и гребёнку ступицы от металлической стружки и грязи.")
    )
    "4WD-31" -> DtcGuide(
        summary = "Отклонение сигнала продольного / поперечного G-сенсора системы ATTESA E-TS.",
        suspectParts = listOf("Блок G-сенсоров под центральной консолью", "Разъём и масса блока управления ATTESA в багажнике"),
        repairSteps = listOf("Проверьте надёжность крепления блока G-сенсоров к кузову.", "Осмотрите разъёмы блока ATTESA на окисление.")
    )
    "HICAS-11" -> DtcGuide(
        summary = "Ошибка оптического датчика угла поворота рулевого колеса Super HICAS.",
        suspectParts = listOf("Датчик угла поворота руля (под рулевым колесом)", "Задний электроактуатор рейки Super HICAS"),
        repairSteps = listOf("Выполните калибровку нулевого положения руля.", "Проверьте питание и разъёмы заднего актуатора рейки HICAS.")
    )
    else -> DtcGuide(
        summary = "Зафиксировано отклонение в цепи датчика или исполнительного механизма электронного блока.",
        suspectParts = listOf("Соответствующий датчик / соленоид", "Разъём и проводка до блока управления"),
        repairSteps = listOf("Проверьте надёжность подключения разъёма и отсутствие окислов.", "Очистите память ошибок и выполните контрольную поездку.")
    )
}

@Composable

internal fun DtcTabButton(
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
            .background(if (active) activeCol.copy(alpha = 0.18f) else Color(0xFF0F172A))
            .border(if (active) 1.5.dp else 1.dp, borderCol, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textCol,
            fontSize = 10.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}


internal fun saveDtcReportToFile(
    ctx: Context,
    moduleTitle: String,
    carTitle: String,
    codes: List<ConsultDtc>,
    data: RbTelemetry
): String {
    val dir = File(ctx.filesDir, "dtc_reports").apply { mkdirs() }
    val stampFile = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
    val stampHuman = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(Date())
    val safeMod = moduleTitle.replace(Regex("[^A-Za-zА-Яа-я0-9]"), "_").trim('_')
    val file = File(dir, "DTC_${safeMod}_$stampFile.txt")

    val text = buildString {
        appendLine("=========================================")
        appendLine("ОТЧЁТ ДИАГНОСТИКИ MYNISSAN SKYLINE")
        appendLine("Дата и время: $stampHuman")
        appendLine("Автомобиль: $carTitle")
        appendLine("Блок управления: $moduleTitle")
        appendLine("=========================================")
        appendLine()
        appendLine("СТОП-КАДР ТЕЛЕМЕТРИИ НА МОМЕНТ СОХРАНЕНИЯ:")
        appendLine("• Обороты (RPM): ${data.rpm} об/мин")
        appendLine("• Температура ОЖ: ${data.coolantC} °C")
        appendLine("• Напряжение АКБ: %.2f В".format(data.batteryV))
        appendLine("• Расход воздуха MAF: %.2f В (%.1f г/с)".format(data.maf1Volts, data.mafGs))
        appendLine("• Дроссель TPS: %.2f В (%.0f %%)".format(data.tpsVolts, data.tpsPct))
        appendLine()
        if (codes.isEmpty()) {
            appendLine("РЕЗУЛЬТАТ: Ошибок не обнаружено (Код 55 — система исправна).")
        } else {
            appendLine("НАЙДЕНО ОШИБОК: ${codes.size}")
            appendLine()
            codes.forEachIndexed { index, dtc ->
                val guide = buildModuleDtcGuide(dtc.code)
                appendLine("-----------------------------------------")
                appendLine("${index + 1}. КОД ${dtc.code} — ${dtc.titleRu} (${dtc.descEn})")
                appendLine("Запусков двигателя с момента появления: ${dtc.startsAgo}")
                appendLine()
                appendLine("РАСШИФРОВКА:")
                appendLine(guide.summary)
                appendLine()
                appendLine("ЧТО ПРОВЕРИТЬ В ПЕРВУЮ ОЧЕРЕДЬ:")
                guide.suspectParts.forEach { part -> appendLine("  - $part") }
                appendLine()
                appendLine("ПОШАГОВЫЕ СОВЕТЫ ПО УСТРАНЕНИЮ:")
                guide.repairSteps.forEachIndexed { sIdx, step -> appendLine("  ${sIdx + 1}) $step") }
                appendLine()
            }
        }
    }
    file.writeText(text, Charsets.UTF_8)
    return file.name
}

internal fun saveKnockReportToFile(
    ctx: Context,
    carTitle: String,
    events: List<KnockEvent>,
    data: RbTelemetry
): String {
    val dir = File(ctx.filesDir, "dtc_reports").apply { mkdirs() }
    val stampFile = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
    val stampHuman = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(Date())
    val file = File(dir, "KNOCK_LOG_$stampFile.txt")
    val text = buildString {
        appendLine("=========================================")
        appendLine("ЖУРНАЛ ДЕТОНАЦИИ MYNISSAN SKYLINE")
        appendLine("Дата и время: $stampHuman")
        appendLine("Автомобиль: $carTitle")
        appendLine("Максимальный откат УОЗ за поездку: -${data.maxKnockRetardDeg}°")
        appendLine("=========================================")
        appendLine()
        if (events.isEmpty()) {
            appendLine("РЕЗУЛЬТАТ: Вспышек детонации за поездку не зафиксировано.")
        } else {
            appendLine("ЗАФИКСИРОВАНО ВСПЫШЕК: ${events.size}")
            appendLine()
            events.forEachIndexed { index, ev ->
                appendLine("${index + 1}. [${ev.timeLabel}] Обороты: ${ev.rpm} об/мин | MAF: %.2f В (%.0f г/с) | Load TP: %.1f мс | Откат УОЗ: -${ev.retardDeg}°".format(ev.mafVolts, ev.mafGs, ev.loadTpMs))
            }
            appendLine()
            appendLine("РЕКОМЕНДАЦИИ ПРИ ДЕТОНАЦИИ:")
            appendLine("1. Проверьте октановое число топлива (для турбо RB рекомендуется АИ-98 / АИ-100).")
            appendLine("2. Проверьте давление наддува (нет ли передува выше целевого значения).")
            appendLine("3. Осмотрите свечи зажигания, катушки и давление в топливной рампе под нагрузкой.")
        }
    }
    file.writeText(text, Charsets.UTF_8)
    return file.name
}

internal fun listSavedDtcReports(ctx: Context): List<File> {
    val dir = File(ctx.filesDir, "dtc_reports")
    if (!dir.exists()) return emptyList()
    return dir.listFiles()?.filter { it.isFile && it.extension == "txt" }
        ?.sortedByDescending { it.lastModified() } ?: emptyList()
}

