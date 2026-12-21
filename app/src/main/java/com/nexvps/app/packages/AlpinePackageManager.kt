package com.nexvps.app.packages

import com.nexvps.app.runtime.CommandResult
import com.nexvps.app.runtime.GuestSetup
import com.nexvps.app.runtime.ProotRunner
import com.nexvps.app.runtime.RuntimePaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Operasi apk di dalam rootfs Alpine. Dependensi diselesaikan oleh apk sendiri, bukan oleh aplikasi.
 * Aplikasi hanya menghitung pratinjau lewat `--simulate` dan menampilkannya sebelum perubahan dijalankan.
 */
class AlpinePackageManager(
    private val paths: RuntimePaths,
    private val runner: ProotRunner
) {

    val logs = ApkLogStore(File(paths.runtimeDir, "logs/apk"))

    fun isReady(): Boolean = paths.isRootfsInstalled()

    /** Repositori dari etc/apk/repositories. Baris kosong dan komentar dilewati. */
    fun repositories(): List<String> = readGuestLines("etc/apk/repositories")

    /** Arsitektur dari etc/apk/arch, misalnya aarch64. Null bila berkas tidak terbaca. */
    fun architecture(): String? = readGuestLines("etc/apk/arch").firstOrNull()

    suspend fun search(query: String): Result<List<SearchHit>> = runCatching {
        requireReady()
        require(ApkParsers.isValidName(query)) { INVALID_NAME }
        val hits = ApkParsers.parseSearch(
            exec(ApkCommands.search(query), SHORT_TIMEOUT).requireOk("Pencarian").output
        )
        val installed = listInstalledNames()
        hits.map { it.copy(installed = it.name in installed) }
    }

    suspend fun listInstalled(): Result<List<InstalledPackage>> = runCatching {
        requireReady()
        ApkParsers.parseInstalled(
            exec(ApkCommands.LIST_INSTALLED, SHORT_TIMEOUT).requireOk("Membaca paket terpasang").output
        )
    }

    /** Pratinjau tanpa mengubah sistem. Dependensi yang akan ikut dipasang atau dihapus muncul di sini. */
    suspend fun preview(action: ApkAction, names: List<String>): Result<ApkPlan> = runCatching {
        validate(action, names)
        val out = exec(
            ApkCommands.change(action, names, simulate = true),
            SIMULATE_TIMEOUT,
            network = false
        ).requireOk("Pratinjau ${action.label.lowercase()}")
        ApkParsers.parsePlan(out.output)
    }

    suspend fun updateIndex(onLine: (String) -> Unit): Result<Unit> = runCatching {
        requireReady()
        exec(ApkCommands.UPDATE, NETWORK_TIMEOUT, network = true, onLine = onLine)
            .requireOk("Pembaruan indeks")
        Unit
    }

    suspend fun apply(action: ApkAction, names: List<String>, onLine: (String) -> Unit): Result<Unit> = runCatching {
        validate(action, names)
        exec(
            ApkCommands.change(action, names, simulate = false),
            APPLY_TIMEOUT,
            network = action != ApkAction.REMOVE,
            onLine = onLine
        ).requireOk(action.label)
        Unit
    }

    private suspend fun listInstalledNames(): Set<String> =
        ApkParsers.parseInstalled(
            exec(ApkCommands.LIST_INSTALLED, SHORT_TIMEOUT).requireOk("Membaca paket terpasang").output
        ).map { it.name }.toSet()

    private fun validate(action: ApkAction, names: List<String>) {
        requireReady()
        if (action == ApkAction.UPGRADE) {
            require(names.isEmpty()) { "Peningkatan tidak menerima nama paket." }
            return
        }
        require(names.isNotEmpty()) { "Pilih paket dulu." }
        names.forEach { require(ApkParsers.isValidName(it)) { "Nama paket tidak valid: \"$it\"" } }
        if (action == ApkAction.REMOVE) {
            val blocked = names.filter { it in ApkCommands.PROTECTED }
            require(blocked.isEmpty()) { "Paket inti tidak boleh dihapus: ${blocked.joinToString()}" }
        }
    }

    private fun requireReady() {
        check(paths.isRootfsInstalled()) { "Rootfs belum terpasang. Install dulu di tab More." }
    }

    private suspend fun exec(
        command: String,
        timeoutSeconds: Long,
        network: Boolean = false,
        onLine: (String) -> Unit = {}
    ): CommandResult {
        if (network) withContext(Dispatchers.IO) { GuestSetup.ensureDns(paths) }
        return runner.execute(command, timeoutSeconds, onLine).getOrThrow()
    }

    private fun CommandResult.requireOk(what: String): CommandResult {
        check(!timedOut) { "$what melewati batas waktu" }
        check(exitCode == 0) {
            "$what gagal (exit $exitCode):\n${output.trimEnd().takeLast(ERROR_TAIL_CHARS)}"
        }
        return this
    }

    private fun readGuestLines(relative: String): List<String> {
        val file = File(paths.rootfsDir, relative)
        if (!file.isFile) return emptyList()
        return file.readLines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
    }

    companion object {
        const val INVALID_NAME = "Gunakan huruf, angka, titik, plus, strip, atau garis bawah."
        private const val SHORT_TIMEOUT = 60L
        private const val SIMULATE_TIMEOUT = 300L
        private const val NETWORK_TIMEOUT = 600L
        private const val APPLY_TIMEOUT = 1_800L
        private const val ERROR_TAIL_CHARS = 800
    }
}
