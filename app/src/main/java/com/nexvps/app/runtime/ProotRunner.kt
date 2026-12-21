package com.nexvps.app.runtime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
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

    suspend fun run(command: String, timeoutSeconds: Long = 60): Result<CommandResult> =
        execute(command, timeoutSeconds)

    /**
     * Menjalankan perintah dan memanggil [onLine] untuk setiap baris begitu tersedia.
     * Callback dipanggil dari thread pembaca, bukan thread UI. Baris tetap dikumpulkan di [CommandResult.output].
     */
    suspend fun execute(
        command: String,
        timeoutSeconds: Long = 60,
        onLine: (String) -> Unit = {}
    ): Result<CommandResult> = withContext(Dispatchers.IO) {
        runCatching {
            binaryIssue()?.let { error(it) }
            check(paths.isRootfsInstalled()) { "Rootfs belum terpasang" }
            paths.tmpDir.mkdirs()

            val builder = ProcessBuilder(
                ProotCommand.guestArgs(paths, listOf("/bin/sh", "-c", command))
            ).redirectErrorStream(true)
            builder.environment().apply {
                put("PROOT_LOADER", paths.prootLoader.absolutePath)
                put("PROOT_TMP_DIR", paths.tmpDir.absolutePath)
                // Linker Android tidak mencari DT_NEEDED di nativeLibraryDir untuk executable yang dijalankan langsung.
                put("LD_LIBRARY_PATH", paths.nativeLibDir.absolutePath)
            }
            val process = builder.start()
            // Tidak ada input interaktif. Menutup stdin mencegah skrip paket menunggu input yang tidak akan datang.
            process.outputStream.close()

            // Baca output di thread terpisah agar timeout tetap berlaku bila proses macet.
            val output = StringBuilder()
            val reader = Thread {
                try {
                    process.inputStream.bufferedReader().forEachLine { line ->
                        synchronized(output) { output.appendLine(line) }
                        onLine(line)
                    }
                } catch (e: IOException) {
                    // pipe ditutup saat proses dihentikan
                }
            }
            reader.isDaemon = true
            reader.start()

            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) process.destroyForcibly()
            reader.join(if (finished) 5_000 else 2_000)

            val text = synchronized(output) { output.toString() }
            CommandResult(
                exitCode = if (finished) process.exitValue() else -1,
                output = text,
                timedOut = !finished
            )
        }
    }
}
