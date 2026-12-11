package com.mynissan.skyline.screens.maps

// Общие оси 16x16 топливной и зажигательной карт Consult (RPM по строкам, Load TP по столбцам).
val MAP_RPM_AXIS = listOf(800, 1200, 1600, 2000, 2400, 2800, 3200, 3600, 4000, 4400, 4800, 5200, 5600, 6000, 6800, 7600)
val MAP_TP_AXIS = listOf(0.8f, 1.2f, 1.6f, 2.0f, 2.5f, 3.0f, 3.6f, 4.3f, 5.0f, 5.8f, 6.6f, 7.6f, 8.8f, 10.0f, 11.5f, 13.0f)

// Построение базовой топливной карты AFR для выбранного двигателя.
// romLoaded=true слегка сдвигает значения, имитируя вычитанные из ЭБУ данные.
fun buildBaseAfrTable(engine: String, romLoaded: Boolean): Array<FloatArray> {
    val shift = if (romLoaded) -0.1f else 0f
    val richBoost = if (engine.contains("26")) 11.1f else 11.4f
    return Array(16) { r ->
        FloatArray(16) { c ->
            val rpmFactor = r / 15f
            val loadFactor = c / 15f
            val base = 14.7f - (loadFactor * (14.7f - richBoost)) - (rpmFactor * 0.25f) + shift
            ((base * 10f).toInt() / 10f).coerceIn(10.8f, 14.7f)
        }
    }
}

// Построение базовой карты зажигания (УОЗ в градусах до ВМТ) для выбранного двигателя.
fun buildBaseIgnTable(engine: String, romLoaded: Boolean): Array<IntArray> {
    val romTrim = if (romLoaded) 1 else 0
    val baseIdle = if (engine.contains("NEO")) 36 else 38
    return Array(16) { r ->
        IntArray(16) { c ->
            val rpmBonus = (r * 0.45f).toInt()
            val loadRetard = (c * 1.68f).toInt()
            (baseIdle + rpmBonus - loadRetard + romTrim).coerceIn(11, 45)
        }
    }
}
