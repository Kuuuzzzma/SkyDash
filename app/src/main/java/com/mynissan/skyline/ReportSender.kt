package com.mynissan.skyline

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Отправка лога диагностики разработчику.
 *
 * Каналы:
 *  1. Telegram — открыть чат t.me/Kuuuzzzma с прикреплённым файлом лога
 *     (через системный chooser; пользователь выбирает Telegram/почту/мессенджер).
 *  2. Почтовый ящик — запасной канал a2044149@gmail.com.
 */
object ReportSender {
    const val TELEGRAM_USER = "Kuuuzzzma"
    const val TELEGRAM_URL = "https://t.me/$TELEGRAM_USER"
    const val SUPPORT_EMAIL = "a2044149@gmail.com"

    /** Собрать текст: лог диагностики + контекст авто. */
    fun buildLogText(ctx: Context, statusText: String = ""): String {
        val prof = CarProfileStore.profile.value
        val tel = ConsultManager.telemetry.value
        return buildString {
            appendLine("=== SkyDash — лог диагностики ===")
            appendLine("Авто: ${prof.displayTitle} (${prof.modelName.ifBlank { prof.chassis }})")
            appendLine("Двигатель: ${prof.engine}")
            appendLine("КПП: ${prof.gearbox}")
            appendLine("Год: ${prof.year}")
            appendLine("Маслокулер: ${if (prof.hasOilCooler) "да" else "нет"} | HICAS: ${if (prof.hasRearHicas) "да" else "нет"} | 4WD: ${if (prof.hasAttesa) "да" else "нет"}")
            appendLine("Версия: ${AppSettingsStore.currentVersionName(ctx).ifBlank { "1.2" }}")
            appendLine("ECU: ${tel.ecuId.ifBlank { "не определён" }}")
            appendLine("Протокол: ${tel.protocolLabel.ifBlank { "не определён" }}")
            if (statusText.isNotBlank()) appendLine("Статус: $statusText")
            appendLine("Время: " + java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date()))
            appendLine()
            append(ConsultDebugLog.dumpText())
        }
    }

    /**
     * Отправить лог: подготовить файл и открыть системный chooser.
     */
    fun sendLog(ctx: Context, logText: String, onNote: (String) -> Unit) {
        onNote("Подготовка лога (${logText.length} симв.)...")
        CoroutineScope(Dispatchers.IO).launch {
            val ok = withContext(Dispatchers.Main) { openChooser(ctx, logText) }
            withContext(Dispatchers.Main) {
                onNote(if (ok) "Открыт выбор приложения для отправки лога" else "Не удалось открыть окно отправки")
            }
        }
    }

    /** Открыть системный chooser отправки файла лога. */
    private fun openChooser(ctx: Context, text: String): Boolean {
        return runCatching {
            val prof = CarProfileStore.profile.value
            val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
            val dir = java.io.File(ctx.cacheDir, "shared_logs").apply { mkdirs() }
            val file = java.io.File(dir, "SkyDash_log_${stamp}.txt")
            file.writeText(text, Charsets.UTF_8)
            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            val subject = "SkyDash лог — ${prof.displayTitle}"
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, "Лог SkyDash: ${file.name}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                clipData = android.content.ClipData.newRawUri("log", uri)
            }
            val chooser = Intent.createChooser(send, "Отправить лог SkyDash").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(chooser)
            true
        }.getOrDefault(false)
    }
}
