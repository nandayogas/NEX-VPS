package com.nexvps.app.runtime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

data class CommandResult(
    val exitCode: Int,
    val output: String,
    val timedOut: Boolean
)

/**
 * Menjalankan perintah di dalam rootfs Alpine lewat PRoot. Output diambil apa adanya, tanpa data contoh.
 */
class ProotRunner(private val paths: RuntimePaths) {

    fun binaryIssue(): String? = when {
        !paths.prootBinary.isFile -> "libproot.so tidak ditemukan di ${paths.prootBinary.absolutePath}. Lihat docs/phase-2.md."
        !paths.prootBinary.canExecute() -> "libproot.so tidak bisa dieksekusi."
        !paths.prootLoader.isFile -> "libproot-loader.so tidak ditemukan. Lihat docs/phase-2.md."
        else -> null
    }

    suspend fun run(command: String, timeoutSeconds: Long = 60): Result<CommandResult> = withContext(Dispatchers.IO) {
        runCatching {
            binaryIssue()?.let { error(it) }
            check(paths.isRootfsInstalled()) { "Rootfs belum terpasang" }
            paths.tmpDir.mkdirs()

            val args = listOf(
                paths.prootBinary.absolutePath,
                "-0",
                "--link2symlink",
                "-r", paths.rootfsDir.absolutePath,
                "-b", "/dev",
                "-b", "/proc",
                "-w", "/root",
                "/usr/bin/env", "-i",
                "HOME=/root",
                "TERM=xterm-256color",
                "LANG=C.UTF-8",
                "PATH=${RuntimeConfig.GUEST_PATH}",
                "/bin/sh", "-c", command
            )

            val builder = ProcessBuilder(args).redirectErrorStream(true)
            builder.environment().apply {
                put("PROOT_LOADER", paths.prootLoader.absolutePath)
                put("PROOT_TMP_DIR", paths.tmpDir.absolutePath)
                // Linker Android tidak mencari DT_NEEDED di nativeLibraryDir untuk executable yang dijalankan langsung.
                put("LD_LIBRARY_PATH", paths.nativeLibDir.absolutePath)
            }
            val process = builder.start()

            // Baca output di thread terpisah agar timeout tetap berlaku bila proses macet.
            val output = StringBuilder()
            val reader = Thread {
                process.inputStream.bufferedReader().forEachLine { line ->
                    synchronized(output) { output.appendLine(line) }
                }
            }
            reader.start()

            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) process.destroyForcibly()
            reader.join(2_000)

            val text = synchronized(output) { output.toString() }
            CommandResult(
                exitCode = if (finished) process.exitValue() else -1,
                output = text,
                timedOut = !finished
            )
        }
    }
}
