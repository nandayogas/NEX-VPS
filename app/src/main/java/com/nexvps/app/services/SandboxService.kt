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
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nexvps.app.MainActivity
import com.nexvps.app.monitor.ProcParsers
import com.nexvps.app.runtime.RuntimePaths
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Foreground service yang menjaga proses tetap hidup selama ada layanan yang berjalan,
 * dan menjalankan watchdog untuk batas memori per layanan.
 *
 * Pemakaian dicatat per ID layanan. Service berhenti saat tidak ada layanan yang tercatat.
 * Karena service ini berjalan di proses aplikasi, catatannya selalu sesuai dengan proses yang hidup.
 */
class SandboxService : Service() {

    companion object {
        private const val CHANNEL_ID = "nex_sandbox"
        private const val NOTIF_ID = 1
        private const val WATCH_INTERVAL_MS = 5_000L
        private const val EXTRA_ID = "service_id"
        private const val TAG = "NexSandbox"
        private val lock = Any()
        private val users = HashSet<String>()

        fun acquire(context: Context, serviceId: String) {
            val app = context.applicationContext
            synchronized(lock) {
                // Selalu dipanggil, supaya service hidup lagi walaupun ID masih tercatat
                // dari sesi sebelumnya yang proses-nya sudah mati.
                users.add(serviceId)
                try {
                    val intent = Intent(app, SandboxService::class.java).putExtra(EXTRA_ID, serviceId)
                    ContextCompat.startForegroundService(app, intent)
                } catch (e: Exception) {
                    users.remove(serviceId)
                    throw e
                }
            }
        }

        fun release(context: Context, serviceId: String) {
            val app = context.applicationContext
            synchronized(lock) {
                users.remove(serviceId)
                if (users.isEmpty()) app.stopService(Intent(app, SandboxService::class.java))
            }
        }
    }

    private val watching = AtomicBoolean(false)
    private var watchdog: Thread? = null
    private lateinit var manager: ServiceManager
    @Volatile private var lowRam = false

    override fun onCreate() {
        super.onCreate()
        manager = ServiceManager(RuntimePaths(this))
        Log.i(TAG, "SandboxService onCreate")
        val channels = getSystemService(NotificationManager::class.java)
        if (channels.getNotificationChannel(CHANNEL_ID) == null) {
            channels.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Layanan NEX VPS", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val who = intent?.getStringExtra(EXTRA_ID)
        Services.ALL.firstOrNull { it.id == who }?.let {
            manager.appendLog(it, "Foreground service aktif (onStartCommand).")
        }
        val notification = buildNotification(lowRam)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
        if (watching.compareAndSet(false, true)) {
            watchdog = Thread({ watchLoop() }, "nex-watchdog").apply { isDaemon = true; start() }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        watching.set(false)
        watchdog?.interrupt()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun watchLoop() {
        while (watching.get()) {
            try {
                Thread.sleep(WATCH_INTERVAL_MS)
                enforceMemoryLimits()
                updateLowRam()
            } catch (_: InterruptedException) {
                return
            } catch (_: Exception) {
                // Satu pembacaan yang gagal tidak boleh mematikan watchdog.
            }
        }
    }

    private fun enforceMemoryLimits() {
        for (spec in Services.ALL) {
            val limit = manager.readLimitMb(spec)
            if (limit <= 0) continue
            val rss = manager.rssKb(spec) ?: continue
            if (!MemoryLimit.exceeds(rss, limit)) continue
            manager.appendLog(spec, "Dihentikan: RAM ${rss / 1024} MB melewati batas $limit MB.")
            runBlocking { manager.stop(spec) }
            release(this, spec.id)
        }
    }

    private fun updateLowRam() {
        val mem = runCatching { ProcParsers.parseMemInfo(File("/proc/meminfo").readText()) }
            .getOrDefault(emptyMap())
        val low = MemoryLimit.isLowRam(mem["MemTotal"], mem["MemAvailable"])
        if (low != lowRam) {
            lowRam = low
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(low))
        }
    }

    private fun buildNotification(low: Boolean): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = if (low) {
            "RAM hampir habis. Layanan dengan batas memori akan dihentikan jika melewatinya."
        } else {
            "Ada layanan yang aktif. Ketuk untuk membuka aplikasi."
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("NEX VPS berjalan")
            .setContentText(text)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setSilent(!low)
            .build()
    }
}
