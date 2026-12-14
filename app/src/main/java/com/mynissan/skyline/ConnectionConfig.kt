package com.mynissan.skyline

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

enum class ConnectionMode(val title: String) {
    AUTO("Авто (USB + Bluetooth)"),
    USB_ONLY("Только USB OTG"),
    BLUETOOTH_ONLY("Bluetooth (выбор сопряжённого устройства)")
}

enum class ProtocolMode(val title: String) {
    AUTO("Авто"),
    CONSULT_I("Consult I (14-pin)"),
    CONSULT_II_DDL2("Consult II (16-pin K-Line / DDL2)"),
    CONSULT_III_CAN("Consult III (16-pin CAN)"),
    OBD2_ELM327("OBD-II (ELM327)")
}

data class ConnectionConfig(
    val mode: ConnectionMode = ConnectionMode.AUTO,
    val protocol: ProtocolMode = ProtocolMode.AUTO,
    val btDeviceName: String = "",
    val btDeviceMac: String = ""
)

object ConnectionStore {
    private const val PREFS = "nismo_connection_v1"
    val config = MutableStateFlow(ConnectionConfig())

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val mode = runCatching { ConnectionMode.valueOf(p.getString("mode", ConnectionMode.AUTO.name)!!) }.getOrDefault(ConnectionMode.AUTO)
        val proto = runCatching { ProtocolMode.valueOf(p.getString("protocol", ProtocolMode.AUTO.name)!!) }.getOrDefault(ProtocolMode.AUTO)
        config.value = ConnectionConfig(
            mode = mode,
            protocol = proto,
            btDeviceName = p.getString("bt_name", "") ?: "",
            btDeviceMac = p.getString("bt_mac", "") ?: ""
        )
    }

    fun save(ctx: Context, next: ConnectionConfig) {
        config.value = next
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("mode", next.mode.name)
            .putString("protocol", next.protocol.name)
            .putString("bt_name", next.btDeviceName)
            .putString("bt_mac", next.btDeviceMac)
            .apply()
    }

    fun setMode(ctx: Context, mode: ConnectionMode) = save(ctx, config.value.copy(mode = mode))
    fun setProtocol(ctx: Context, protocol: ProtocolMode) = save(ctx, config.value.copy(protocol = protocol))
    fun setBtDevice(ctx: Context, name: String, mac: String) = save(ctx, config.value.copy(btDeviceName = name, btDeviceMac = mac))
}
