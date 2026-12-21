package com.nexvps.app.services

import android.system.Os
import android.system.OsConstants
import com.nexvps.app.runtime.ProotCommand
import com.nexvps.app.runtime.ProotRunner
import com.nexvps.app.runtime.RuntimePaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap

data class ServiceStatus(val pid: Int?, val running: Boolean)

/**
 * Menjalankan dan menghentikan layanan di dalam rootfs lewat PRoot.
 *
 * - PID disimpan di `runtime/services/<id>.pid`. Folder itu dibind ke `/run/nex` di dalam guest.
 * - Status dibaca ulang dari berkas PID dan cmdline proses, jadi tetap benar setelah aplikasi dibuka lagi.
 * - Output layanan ditulis ke `runtime/services/<id>.log` selama proses hidup.
 * - Layanan berhenti saat aplikasi ditutup, karena Process hanya hidup selama aplikasi berjalan.
 */
class ServiceManager(private val paths: RuntimePaths) {

    private val runner = ProotRunner(paths)
    val servicesDir: File = File(paths.runtimeDir, "services")

    fun isInstalled(spec: ServiceSpec): Boolean = File(paths.rootfsDir, spec.binaryPath).isFile

    fun logFile(spec: ServiceSpec): File = File(servicesDir, "${spec.id}.log")

    private fun pidFile(spec: ServiceSpec): File = File(servicesDir, "${spec.id}.pid")

    fun status(spec: ServiceSpec): ServiceStatus {
        val pid = runCatching { ServiceConfig.parsePid(pidFile(spec).readText()) }.getOrNull()
        val alive = pid != null && isOwnedBy(spec, pid)
        return ServiceStatus(pid = pid.takeIf { alive }, running = alive)
    }

    suspend fun start(spec: ServiceSpec, port: Int): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            check(paths.isRootfsInstalled()) { "Rootfs belum terpasang. Install dulu di tab More." }
            check(isInstalled(spec)) { "${spec.title} belum terpasang. Pasang ${spec.packageName} di tab Apps." }
            runner.binaryIssue()?.let { error(it) }
            check(!status(spec).running) { "${spec.title} sudah berjalan." }
            check(portFree(port)) {
                "Port $port sudah dipakai proses lain. Ganti port di kartu layanan lalu coba lagi."
            }

            paths.ensureDirs()
            servicesDir.mkdirs()
            File(paths.rootfsDir, "run/nex").mkdirs()
            pidFile(spec).delete()

            prepare(spec, port)

            val builder = ProcessBuilder(
                ProotCommand.guestArgs(
                    paths,
                    listOf("/bin/sh", "-c", spec.command),
                    extraBinds = listOf(servicesDir to "/run/nex")
                )
            ).redirectErrorStream(true)
            ProotCommand.hostEnv(paths).forEach { kv ->
                builder.environment()[kv.substringBefore('=')] = kv.substringAfter('=')
            }
            val process = builder.start()
            // Tidak ada input interaktif. Stdin ditutup agar layanan tidak menunggu input.
            process.outputStream.close()
            pumpLog(process, logFile(spec))

            try {
                awaitStarted(spec, process)
            } catch (e: Exception) {
                killIfOwned(spec)
                process.destroy()
                throw e
            }
            running[spec.id] = process
            Unit
        }
    }

    suspend fun stop(spec: ServiceSpec): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val pid = status(spec).pid
            if (pid != null) {
                Os.kill(pid, OsConstants.SIGTERM)
                val deadline = System.currentTimeMillis() + GRACE_MS
                while (isOwnedBy(spec, pid) && System.currentTimeMillis() < deadline) {
                    delay(100)
                }
                if (isOwnedBy(spec, pid)) Os.kill(pid, OsConstants.SIGKILL)
            }
            running.remove(spec.id)?.let { if (it.isAlive) it.destroy() }
            pidFile(spec).delete()
            Unit
        }
    }

    /** Setiap start menulis ulang konfigurasi dengan port terbaru. */
    private suspend fun prepare(spec: ServiceSpec, port: Int) {
        when (spec.id) {
            Services.NGINX.id -> rewriteFile("etc/nginx/http.d/default.conf") {
                ServiceConfig.rewriteNginxListen(it, port)
            }
            Services.SSHD.id -> {
                ensureHostKeys()
                rewriteFile("etc/ssh/sshd_config") { ServiceConfig.rewriteSshdPort(it, port) }
            }
        }
    }

    private suspend fun ensureHostKeys() {
        if (File(paths.rootfsDir, "etc/ssh/ssh_host_ed25519_key").isFile) return
        val result = runner.run("ssh-keygen -A", timeoutSeconds = 120).getOrThrow()
        check(!result.timedOut && result.exitCode == 0) {
            "ssh-keygen -A gagal:\n${result.output.trimEnd().takeLast(ERROR_TAIL_CHARS)}"
        }
    }

    private fun rewriteFile(relative: String, transform: (String) -> String) {
        val file = File(paths.rootfsDir, relative)
        check(file.isFile) { "Berkas konfigurasi tidak ditemukan: /$relative" }
        file.writeText(transform(file.readText()))
    }

    /** Menunggu sampai PID tercatat dan cocok dengan layanan. Gagal bila proses berhenti lebih dulu. */
    private suspend fun awaitStarted(spec: ServiceSpec, process: Process) {
        val deadline = System.currentTimeMillis() + START_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            if (!process.isAlive) {
                error("${spec.title} berhenti saat dijalankan:\n${readLog(spec, LOG_TAIL_LINES)}")
            }
            val pid = runCatching { ServiceConfig.parsePid(pidFile(spec).readText()) }.getOrNull()
            if (pid != null && isOwnedBy(spec, pid)) return
            delay(200)
        }
        error("${spec.title} tidak siap dalam ${START_TIMEOUT_MS / 1000} detik:\n${readLog(spec, LOG_TAIL_LINES)}")
    }

    /**
     * Mencoba bind ke port di host. PRoot tidak memisahkan jaringan, jadi port yang terpakai di guest
     * juga terpakai di host. SO_REUSEADDR tetap menolak bind ke port yang sedang LISTEN, tetapi tidak
     * menolak socket TIME_WAIT sisa koneksi lama.
     */
    fun portFree(port: Int): Boolean = runCatching {
        ServerSocket().use { socket ->
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(port))
        }
    }.isSuccess

    private fun killIfOwned(spec: ServiceSpec) {
        val pid = runCatching { ServiceConfig.parsePid(pidFile(spec).readText()) }.getOrNull() ?: return
        if (isOwnedBy(spec, pid)) runCatching { Os.kill(pid, OsConstants.SIGKILL) }
        pidFile(spec).delete()
    }

    /** Membaca output proses ke berkas log di thread latar belakang. */
    private fun pumpLog(process: Process, log: File) {
        val writer = log.bufferedWriter()
        Thread {
            try {
                process.inputStream.bufferedReader().forEachLine { line ->
                    writer.write(line)
                    writer.newLine()
                    writer.flush()
                }
            } catch (e: IOException) {
                // pipe ditutup saat proses berhenti
            } finally {
                runCatching { writer.close() }
            }
        }.apply {
            isDaemon = true
            name = "svc-log-${log.name}"
            start()
        }
    }

    /** Cocok bila PID masih hidup dan cmdline-nya memuat penanda layanan. Ini mencegah PID yang sudah dipakai proses lain. */
    private fun isOwnedBy(spec: ServiceSpec, pid: Int): Boolean {
        val cmdline = runCatching {
            File("/proc/$pid/cmdline").readBytes().toString(Charsets.UTF_8)
        }.getOrNull() ?: return false
        return cmdline.contains(spec.processMarker)
    }

    fun readLog(spec: ServiceSpec, lines: Int = LOG_TAIL_LINES): String {
        val file = logFile(spec)
        if (!file.isFile) return ""
        return file.readLines().takeLast(lines).joinToString("\n")
    }

    private fun limitFile(spec: ServiceSpec): File = File(servicesDir, "${spec.id}.limit")

    /** Batas RAM dalam MB. 0 berarti tanpa batas. */
    fun readLimitMb(spec: ServiceSpec): Int =
        runCatching { limitFile(spec).readText().trim().toInt() }.getOrDefault(0)

    fun writeLimitMb(spec: ServiceSpec, mb: Int) {
        servicesDir.mkdirs()
        limitFile(spec).writeText(mb.toString())
    }

    /** RSS proses layanan dari /proc/<pid>/status, atau null jika layanan tidak berjalan. */
    fun rssKb(spec: ServiceSpec): Long? {
        val pid = status(spec).pid ?: return null
        return runCatching { MemoryLimit.rssKbFromStatus(File("/proc/$pid/status").readText()) }.getOrNull()
    }

    fun appendLog(spec: ServiceSpec, line: String) {
        runCatching { logFile(spec).appendText("[NEX] $line\n") }
    }

    companion object {
        /** Process proot yang dimulai aplikasi. Disimpan agar tidak dibuang GC selama aplikasi hidup. */
        private val running = ConcurrentHashMap<String, Process>()

        private const val GRACE_MS = 1_500L
        private const val START_TIMEOUT_MS = 10_000L
        private const val LOG_TAIL_LINES = 15
        private const val ERROR_TAIL_CHARS = 600
    }
}
