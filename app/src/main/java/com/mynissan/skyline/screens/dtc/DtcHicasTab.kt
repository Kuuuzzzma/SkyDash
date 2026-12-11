package com.mynissan.skyline.screens.dtc

import com.mynissan.skyline.ConsultDtc
import com.mynissan.skyline.RbTelemetry

internal fun readHicasCodes(data: RbTelemetry): List<ConsultDtc> {
    val found = mutableListOf<ConsultDtc>()
    if (data.demoMode) {
        found.add(ConsultDtc("HICAS-11", "Датчик угла поворота рулевого колеса", "Steering Angle Sensor", 1))
    }
    return found
}
