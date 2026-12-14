package com.mynissan.skyline

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Автостарт при включении зажигания/загрузке устройства.
 * - «Включение при запуске»: стартует фоновый сервис связи без открытия окна.
 * - «Открывать приложение при запуске»: открывает MainActivity на экране.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val isBoot = action == Intent.ACTION_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON" ||
            action == "android.hardware.usb.action.USB_DEVICE_ATTACHED"
        if (!isBoot) return

        AppSettingsStore.load(context)

        if (AppSettingsStore.startOnIgnition.value) {
            // Фоновый старт без окна
            runCatching { BackgroundLinkService.start(context) }
            ConsultDebugLog.add("SYS", "Автостарт: фоновый сервис связи запущен по событию " + action)
        } else if (AppSettingsStore.openOnIgnition.value) {
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            launch?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(launch) }
            ConsultDebugLog.add("SYS", "Автостарт: приложение открыто по событию " + action)
        }
    }
}
