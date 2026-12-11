package com.mynissan.skyline.screens.dtc

import com.mynissan.skyline.ConsultDtc
import com.mynissan.skyline.RbTelemetry

internal fun readEcuCodes(data: RbTelemetry): List<ConsultDtc> {
    val found = mutableListOf<ConsultDtc>()
    if (data.demoMode) {
        found.add(ConsultDtc("34", "Датчик детонации (Knock Sensor)", "Knock Sensor circuit", 2))
    } else {
        if (data.maf1Volts > 4.95f || data.maf1Volts < 0.10f) {
            found.add(ConsultDtc("12", "Расходомер воздуха (MAF Sensor)", "Air Flow Meter out of range", 0))
        }
        if (data.coolantC < -35 || data.coolantC > 130) {
            found.add(ConsultDtc("13", "Датчик температуры ОЖ (ECTS)", "Coolant Temp Sensor circuit", 0))
        }
        if (data.tpsVolts < 0.20f || data.tpsVolts > 4.75f) {
            found.add(ConsultDtc("43", "Датчик положения дросселя (TPS)", "Throttle Position Sensor", 0))
        }
        if (data.o2FaultWarn) {
            found.add(ConsultDtc("33", "Лямбда-зонд (O2 Sensor)", data.o2FaultReason.ifEmpty { "O2 Sensor circuit" }, 1))
        }
    }
    return found
}
