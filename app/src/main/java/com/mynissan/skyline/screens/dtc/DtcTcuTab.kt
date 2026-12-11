package com.mynissan.skyline.screens.dtc

import com.mynissan.skyline.CarProfile
import com.mynissan.skyline.ConsultDtc
import com.mynissan.skyline.RbTelemetry

internal fun readTcuCodes(data: RbTelemetry, carProfile: CarProfile): List<ConsultDtc> {
    val found = mutableListOf<ConsultDtc>()
    if (data.demoMode) {
        found.add(ConsultDtc("AT-07", "Соленоид блокировки ГДТ (Lock-Up)", "TCC Solenoid circuit", 1))
    } else if (data.atfC == null && (!carProfile.isManual || data.isAutomatic)) {
        found.add(ConsultDtc("AT-08", "Датчик температуры масла ATF", "ATF Temp Sensor circuit", 0))
    }
    return found
}
