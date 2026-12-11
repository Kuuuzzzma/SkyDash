package com.mynissan.skyline.screens.dtc

import com.mynissan.skyline.ConsultDtc
import com.mynissan.skyline.RbTelemetry

internal fun readAbsCodes(data: RbTelemetry): List<ConsultDtc> {
    val found = mutableListOf<ConsultDtc>()
    if (data.demoMode) {
        found.add(ConsultDtc("ABS-21", "Передний правый датчик скорости колеса", "Front Right Wheel Sensor", 0))
    }
    return found
}
