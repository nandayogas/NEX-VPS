package com.nexvps.app.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nexvps.app.MainActivity

/**
 * Foreground service yang menjaga proses tetap hidup selama ada layanan yang berjalan.
 *
 * Pemakaian dihitung di dalam proses: setiap layanan yang berhasil dimulai memanggil [acquire],
 * dan setiap layanan yang berhenti memanggil [release]. Service berhenti saat hitungannya nol.
 * Karena service ini berjalan di proses aplikasi, hitungan selalu sesuai dengan proses yang hidup.
 */
class SandboxService : Service() {

    companion object {
        private const val CHANNEL_ID = "nex_sandbox"
        private const val NOTIF_ID = 1
        private val lock = Any()
        private var users = 0

        fun acquire(context: Context) {
            val app = context.applicationContext
            synchronized(lock) {
                users++
                if (users == 1) {
                    ContextCompat.startForegroundService(app, Intent(app, SandboxService::class.java))
                }
            }
        }

        fun release(context: Context) {
            val app = context.applicationContext
            synchronized(lock) {
                if (users > 0) users--
                if (users == 0) app.stopService(Intent(app, SandboxService::class.java))
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Layanan NEX VPS", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("NEX VPS berjalan")
            .setContentText("Ada layanan yang aktif. Ketuk untuk membuka aplikasi.")
            .setContentIntent(openApp)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }
}
