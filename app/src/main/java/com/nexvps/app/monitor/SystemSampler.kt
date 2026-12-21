package com.nexvps.app.monitor

import android.content.Context
import android.net.TrafficStats
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import java.io.File

data class SystemSnapshot(
    val memTotalKb: Long?,
    val memAvailableKb: Long?,
    val cpuPercent: Double?,
    val deviceUptimeSec: Double?,
    val storageTotalBytes: Long?,
    val storageFreeBytes: Long?,
    val rxBytesPerSec: Double?,
    val txBytesPerSec: Double?,
    val rxTotalBytes: Long?,
    val txTotalBytes: Long?
)

/**
 * Mengambil metrik perangkat. Setiap nilai yang tidak bisa dibaca dikembalikan sebagai null,
 * bukan angka pengganti.
 */
class SystemSampler(private val context: Context) {

    private val uid = Process.myUid()
    private var prevCpu: ProcParsers.CpuTicks? = null
    private var prevRx = -1L
    private var prevTx = -1L
    private var prevNanos = 0L

    fun sample(): SystemSnapshot {
        val now = System.nanoTime()

        val mem = runCatching { ProcParsers.parseMemInfo(File("/proc/meminfo").readText()) }
            .getOrDefault(emptyMap())

        val cpuNow = runCatching { ProcParsers.parseCpuTicks(File("/proc/stat").readText()) }.getOrNull()
        val cpuPrev = prevCpu
        val cpuPercent = if (cpuNow != null && cpuPrev != null) {
            val dTotal = cpuNow.total - cpuPrev.total
            val dIdle = cpuNow.idle - cpuPrev.idle
            if (dTotal > 0) ((1.0 - dIdle.toDouble() / dTotal) * 100.0).coerceIn(0.0, 100.0) else null
        } else {
            null
        }
        if (cpuNow != null) prevCpu = cpuNow

        // elapsedRealtime tersedia di semua Android 8+ tanpa bergantung pada /proc.
        val uptime = SystemClock.elapsedRealtime() / 1000.0

        val fs = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()

        val rx = TrafficStats.getUidRxBytes(uid)
        val tx = TrafficStats.getUidTxBytes(uid)
        val elapsed = if (prevNanos > 0) (now - prevNanos) / 1e9 else 0.0
        val rxRate = if (elapsed > 0 && prevRx >= 0 && rx >= 0) (rx - prevRx).toDouble() / elapsed else null
        val txRate = if (elapsed > 0 && prevTx >= 0 && tx >= 0) (tx - prevTx).toDouble() / elapsed else null
        prevNanos = now
        prevRx = rx
        prevTx = tx

        return SystemSnapshot(
            memTotalKb = mem["MemTotal"],
            memAvailableKb = mem["MemAvailable"],
            cpuPercent = cpuPercent,
            deviceUptimeSec = uptime,
            storageTotalBytes = fs?.totalBytes,
            storageFreeBytes = fs?.availableBytes,
            rxBytesPerSec = rxRate?.coerceAtLeast(0.0),
            txBytesPerSec = txRate?.coerceAtLeast(0.0),
            rxTotalBytes = rx.takeIf { it >= 0 },
            txTotalBytes = tx.takeIf { it >= 0 }
        )
    }
}
