package com.nexvps.app.monitor

import android.os.Process
import android.system.Os
import android.system.OsConstants
import java.io.File

data class GuestProcess(
    val pid: Int,
    val name: String,
    val command: String,
    val state: String,
    val rssKb: Long,
    val threads: Int,
    val cpuPercent: Double?,
    val startTicks: Long,
    val isSelf: Boolean,
    val isGuestRuntime: Boolean
)

/**
 * Membaca proses milik uid aplikasi dari /proc. Proses PRoot dan turunannya berjalan dengan uid ini,
 * sehingga hanya proses NEX VPS yang ditampilkan, bukan proses aplikasi lain.
 */
class ProcessMonitor(
    private val myUid: Int = Process.myUid(),
    private val myPid: Int = Process.myPid()
) {
    private val prevTicks = HashMap<Int, Long>()
    private var prevNanos = 0L

    /** CPU% dihitung dari selisih ticks sejak pemanggilan sebelumnya, jadi nilai pertama null. */
    fun list(): List<GuestProcess> {
        val now = System.nanoTime()
        val elapsed = if (prevNanos > 0) (now - prevNanos) / 1e9 else 0.0
        val dirs = File("/proc").listFiles { f ->
            f.isDirectory && f.name.isNotEmpty() && f.name.all { it.isDigit() }
        } ?: return emptyList()

        val nowTicks = HashMap<Int, Long>()
        val out = ArrayList<GuestProcess>()
        for (dir in dirs) {
            val pid = dir.name.toIntOrNull() ?: continue
            val status = runCatching { ProcParsers.parseStatus(File(dir, "status").readText()) }
                .getOrNull() ?: continue
            if (status.effectiveUid != myUid) continue

            val stat = runCatching { ProcParsers.parseStat(File(dir, "stat").readText()) }.getOrNull()
            val ticks = if (stat != null) stat.utime + stat.stime else 0L
            nowTicks[pid] = ticks

            val before = prevTicks[pid]
            val cpu = if (elapsed > 0 && before != null) {
                ((ticks - before) / ProcParsers.TICKS_PER_SEC / elapsed * 100.0).coerceAtLeast(0.0)
            } else {
                null
            }

            val cmd = runCatching {
                String(File(dir, "cmdline").readBytes(), Charsets.UTF_8)
                    .split('\u0000')
                    .filter { it.isNotEmpty() }
                    .joinToString(" ")
            }.getOrDefault("")

            out += GuestProcess(
                pid = pid,
                name = status.name,
                command = cmd.ifBlank { status.name },
                state = status.state,
                rssKb = status.rssKb,
                threads = status.threads,
                cpuPercent = cpu,
                startTicks = stat?.startTicks ?: 0L,
                isSelf = pid == myPid,
                isGuestRuntime = cmd.contains("libproot")
            )
        }
        prevTicks.clear()
        prevTicks.putAll(nowTicks)
        prevNanos = now
        return out.sortedByDescending { it.rssKb }
    }

    /**
     * Mengirim SIGHUP. Shell interaktif (bash -l) mengabaikan SIGTERM, tetapi berhenti saat
     * terminalnya tertutup, dan SIGHUP adalah sinyal yang sama dengan yang dipakai saat menutup sesi terminal.
     * Aplikasi sendiri tidak pernah dihentikan lewat fungsi ini.
     */
    fun terminate(pid: Int): Result<Unit> = runCatching {
        require(pid != myPid) { "Tidak bisa menghentikan aplikasi NEX VPS sendiri" }
        Os.kill(pid, OsConstants.SIGHUP)
    }

    /** Dipanggil setelah jeda. Hanya mengirim SIGKILL bila proses masih ada. */
    fun forceKill(pid: Int): Result<Unit> = runCatching {
        require(pid != myPid) { "Tidak bisa menghentikan aplikasi NEX VPS sendiri" }
        if (File("/proc/$pid").exists()) Os.kill(pid, OsConstants.SIGKILL)
    }
}
