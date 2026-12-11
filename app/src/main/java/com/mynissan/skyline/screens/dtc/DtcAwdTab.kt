package com.mynissan.skyline.screens.dtc

import com.mynissan.skyline.ConsultDtc
import com.mynissan.skyline.RbTelemetry

internal fun readAwdCodes(data: RbTelemetry): List<ConsultDtc> {
    val found = mutableListOf<ConsultDtc>()
    if (data.demoMode) {
        found.add(ConsultDtc("4WD-31", "Датчик ускорения G-сенсор ATTESA", "G-Sensor circuit", 3))
    }
    return found
}
