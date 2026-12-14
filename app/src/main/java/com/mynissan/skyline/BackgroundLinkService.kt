package com.mynissan.skyline

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder

/**
 * Foreground-сервис «работать в фоне»: держит цикл связи ConsultTransport
 * активным, когда пользователь сворачивает/закрывает окно приложения.
 */
class BackgroundLinkService : Service() {
    companion object {
        private const val CHANNEL_ID = "skydash_bg_link"
        private const val NOTIF_ID = 0x53 // 'S'
        private var running = false

        fun start(ctx: Context) {
            if (running) return
            val intent = Intent(ctx, BackgroundLinkService::class.java)
            ContextCompat.startForegroundServiceCompat(ctx, intent)
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, BackgroundLinkService::class.java))
            running = false
        }
    }

    override fun onCreate() {
        super.onCreate()
        running = true
        createChannel()
        startForeground(NOTIF_ID, buildNotification())
        // Убеждаемся, что ядро связи запущено (ConsultManager.start вызван в MainActivity)
        ConsultDebugLog.add("SYS", "Фоновый сервис связи запущен (foreground)")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        ConsultDebugLog.add("SYS", "Фоновый сервис связи остановлен")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Связь с ЭБУ в фоне",
                NotificationManager.IMPORTANCE_LOW
            )
            ch.description = "Держит канал связи с ЭБУ активным, когда приложение свёрнуто"
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val prof = CarProfileStore.profile.value
        val title = "SkyDash — связь активна"
        val text = "Фоновое чтение ЭБУ • ${prof.shortTitle}"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setOngoing(true)
                .build()
        }
    }
}

// Небольшая обёртка, чтобы не тащить androidx.core в этот файл.
private object ContextCompat {
    fun startForegroundServiceCompat(ctx: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ctx.startForegroundService(intent)
        } else {
            ctx.startService(intent)
        }
    }
}
