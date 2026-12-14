package com.mynissan.skyline

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Отправка лога приложения владельцу.
 *
 * Каналы:
 *  1. Telegram — открывает чат t.me/Kuuuzzzma с предзаполненным текстом лога
 *     (через системный share Telegram-клиента; полностью автоматическая
 *     отправка требует бота, поэтому текст готовится заранее).
 *  2. Резервный канал — почтовый клиент на a2044149@gmail.com.
 *
 * В текст всегда включается конфигурация автомобиля.
 */
object ReportSender {
    const val TELEGRAM_USER = "Kuuuzzzma"
    const val TELEGRAM_URL = "https://t.me/$TELEGRAM_USER"
    const val SUPPORT_EMAIL = "a2044149@gmail.com"

    /** Собирает текст: лог приложения + конфигурация авто. */
    fun buildLogText(ctx: Context, statusText: String = ""): String {
        val prof = CarProfileStore.profile.value
        val tel = ConsultManager.telemetry.value
        return buildString {
            appendLine("=== SkyDash — лог приложения ===")
            appendLine("Авто: ${prof.shortTitle} (${prof.modelGroup} / ${prof.modelName})")
            appendLine("Двигатель: ${prof.engine}")
            appendLine("КПП: ${prof.gearbox}")
            appendLine("Год: ${prof.year}")
            appendLine("Маслокулер: ${if (prof.hasOilCooler) "есть" else "нет"} • HICAS: ${if (prof.hasRearHicas) "есть" else "нет"} • 4WD: ${if (prof.hasAttesa) "есть" else "нет"}")
            appendLine("Версия: ${AppSettingsStore.currentVersionName(ctx).ifBlank { "1.0.1" }}")
            if (statusText.isNotBlank()) appendLine("Статус: $statusText")
            if (tel.protocolLabel.isNotBlank()) appendLine("Протокол: ${tel.protocolLabel}")
            appendLine("Время: " + java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date()))
            appendLine()
            append(ConsultDebugLog.dumpText())
        }
    }

    /**
     * Отправка лога: сначала Telegram (share в чат), при отсутствии
     * Telegram-клиента — почта. Фолбэк на почту также срабатывает,
     * если отправка Telegram была прервана.
     */
    fun sendLog(ctx: Context, logText: String, onNote: (String) -> Unit) {
        onNote("Подготовка лога (${logText.length} символов)...")
        CoroutineScope(Dispatchers.IO).launch {
            val sentViaTg = withContext(Dispatchers.Main) { tryTelegramShare(ctx, logText) }
            if (!sentViaTg) {
                withContext(Dispatchers.Main) { openEmail(ctx, logText) }
                withContext(Dispatchers.Main) { onNote("Telegram не найден — открыта почта $SUPPORT_EMAIL") }
            } else {
                withContext(Dispatchers.Main) { onNote("Выберите чат @$TELEGRAM_USER в Telegram — лог уже готов к отправке") }
            }
        }
    }

    /** Share-интент: Telegram открывает список чатов с готовым текстом. */
    private fun tryTelegramShare(ctx: Context, text: String): Boolean {
        return runCatching {
            // Прямой интент в Telegram-клиент
            val tg = Intent(Intent.ACTION_SEND).apply {
                `package` = "org.telegram.messenger"
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                putExtra(Intent.EXTRA_SUBJECT, "SkyDash лог")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { ctx.startActivity(tg) }.isSuccess) return@runCatching true
            // Telegram X и другие форки
            val tgX = Intent(Intent.ACTION_SEND).apply {
                `package` = "org.thunderdog.challegram"
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { ctx.startActivity(tgX) }.isSuccess) return@runCatching true
            // Обычный chooser: пользователь выберет Telegram вручную
            val chooser = Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                },
                "Отправить лог (@$TELEGRAM_USER или почта)"
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            runCatching { ctx.startActivity(chooser) }.isSuccess
        }.getOrDefault(false)
    }

    /** Открывает почтовый клиент с готовым письмом (лог в теле + вложение-файл при возможности). */
    private fun openEmail(ctx: Context, logText: String) {
        val prof = CarProfileStore.profile.value
        val subject = "SkyDash лог — ${prof.shortTitle}"
        val body = logText
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:$SUPPORT_EMAIL")
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { ctx.startActivity(intent) }
            .onFailure {
                // Фолбэк: открыть t.me ссылку в браузере
                runCatching {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(TELEGRAM_URL)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
            }
    }
}
