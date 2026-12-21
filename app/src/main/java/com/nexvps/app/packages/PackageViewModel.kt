package com.nexvps.app.packages

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexvps.app.runtime.ProotRunner
import com.nexvps.app.runtime.RuntimePaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class PackageViewModel(application: Application) : AndroidViewModel(application) {

    private val paths = RuntimePaths(application)
    private val manager = AlpinePackageManager(paths, ProotRunner(paths))

    var ready by mutableStateOf(manager.isReady())
        private set

    var architecture by mutableStateOf<String?>(null)
        private set

    val repositories = mutableStateListOf<String>()
    val installed = mutableStateListOf<InstalledPackage>()
    val searchHits = mutableStateListOf<SearchHit>()
    val logLines = mutableStateListOf<String>()

    var searchQuery by mutableStateOf("")
    var searchStatus by mutableStateOf<String?>(null)
        private set

    var installedFilter by mutableStateOf("")

    var busy by mutableStateOf(false)
        private set

    var operationLabel by mutableStateOf<String?>(null)
        private set

    /** Fraksi 0..1 dari baris `(i/n)` apk. Null berarti belum ada progres yang bisa dihitung. */
    var progress by mutableStateOf<Float?>(null)
        private set

    var banner by mutableStateOf<String?>(null)
        private set

    var bannerIsError by mutableStateOf(false)
        private set

    var pending by mutableStateOf<PendingAction?>(null)
        private set

    var logFiles by mutableStateOf<List<File>>(emptyList())
        private set

    /** Nama berkas dan isinya, bila pengguna sedang membuka log lama. */
    var openedLog by mutableStateOf<Pair<String, String>?>(null)
        private set

    /** Membaca status dari sistem: arsitektur, repositori, daftar paket terpasang, dan log. */
    fun refresh() {
        ready = manager.isReady()
        viewModelScope.launch {
            val (arch, repos, files) = withContext(Dispatchers.IO) {
                Triple(manager.architecture(), manager.repositories(), manager.logs.list())
            }
            architecture = arch
            repositories.clear()
            repositories.addAll(repos)
            logFiles = files

            if (ready) {
                manager.listInstalled().fold(
                    onSuccess = { list ->
                        installed.clear()
                        installed.addAll(list)
                        markSearchHits()
                    },
                    onFailure = { showError("Gagal membaca paket terpasang: ${it.message}") }
                )
            }
        }
    }

    fun search() {
        val query = searchQuery.trim()
        when {
            query.isEmpty() -> {
                searchStatus = "Ketik nama atau kata kunci paket."
                return
            }
            !ApkParsers.isValidName(query) -> {
                searchStatus = AlpinePackageManager.INVALID_NAME
                return
            }
        }
        viewModelScope.launch {
            searchStatus = "Mencari..."
            manager.search(query).fold(
                onSuccess = { hits ->
                    searchHits.clear()
                    searchHits.addAll(hits)
                    searchStatus = if (hits.isEmpty()) {
                        "Tidak ada paket cocok. Jika indeks belum pernah diperbarui, tekan Perbarui indeks."
                    } else {
                        "${hits.size} hasil"
                    }
                },
                onFailure = {
                    searchHits.clear()
                    searchStatus = "Pencarian gagal: ${it.message}"
                }
            )
        }
    }

    fun requestInstall(name: String) = requestPlan(ApkAction.INSTALL, listOf(name))

    fun requestRemove(name: String) = requestPlan(ApkAction.REMOVE, listOf(name))

    fun requestUpgradeAll() = requestPlan(ApkAction.UPGRADE, emptyList())

    /** Pasang semua paket server Fase 7 sekaligus. Pratinjau tetap ditampilkan sebelum konfirmasi. */
    fun requestInstallServerPackages() = requestPlan(ApkAction.INSTALL, ServerPackages.names)

    fun confirmPending() {
        if (busy) return
        val p = pending ?: return
        pending = null
        val label = when (p.action) {
            ApkAction.INSTALL -> "Pasang ${p.names.joinToString()}"
            ApkAction.REMOVE -> "Hapus ${p.names.joinToString()}"
            ApkAction.UPGRADE -> "Tingkatkan semua paket"
        }
        val opName = p.action.name.lowercase()
        runOperation(opName, label) { onLine ->
            manager.apply(p.action, p.names, onLine).getOrThrow()
        }
    }

    fun cancelPending() {
        pending = null
    }

    fun updateIndex() {
        runOperation("update", "Perbarui indeks") { onLine ->
            manager.updateIndex(onLine).getOrThrow()
        }
    }

    fun openLog(file: File) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { manager.logs.read(file) }
            openedLog = file.name to text
        }
    }

    fun closeLog() {
        openedLog = null
    }

    private fun requestPlan(action: ApkAction, names: List<String>) {
        if (busy) return
        pending = PendingAction(action, names)
        viewModelScope.launch {
            busy = true
            try {
                val result = manager.preview(action, names)
                val current = pending
                // Dialog mungkin sudah dibatalkan selama pratinjau berjalan. Hasilnya dibuang dalam kasus itu.
                if (current == null || current.action != action || current.names != names) return@launch
                pending = result.fold(
                    onSuccess = { PendingAction(action, names, plan = it) },
                    onFailure = { PendingAction(action, names, error = it.message ?: "Pratinjau gagal") }
                )
            } finally {
                busy = false
            }
        }
    }

    /**
     * Menjalankan operasi apk dengan log per sesi. Output dipetakan ke baris log dan, bila ada `(i/n)`,
     * ke progres. Log disimpan ke berkas sebelum operasi selesai.
     */
    private fun runOperation(
        opName: String,
        label: String,
        work: suspend (onLine: (String) -> Unit) -> Unit
    ) {
        if (busy) return
        busy = true
        operationLabel = label
        progress = null
        banner = null
        logLines.clear()
        appendLog("$ $label")

        viewModelScope.launch {
            var session: ApkLogSession? = null
            try {
                session = withContext(Dispatchers.IO) { manager.logs.newSession(opName) }
                val logSession = session
                val onLine: (String) -> Unit = { line ->
                    logSession.line(line)
                    viewModelScope.launch(Dispatchers.Main) {
                        appendLog(line)
                        ApkParsers.parseStep(line)?.let { step ->
                            progress = step.index.toFloat() / step.total.coerceAtLeast(1)
                        }
                    }
                }
                work(onLine)
                showSuccess("$label selesai.")
            } catch (e: Exception) {
                showError("$label gagal: ${e.message}")
                appendLog("GAGAL: ${e.message}")
            } finally {
                withContext(Dispatchers.IO) { session?.close() }
                busy = false
                operationLabel = null
                progress = null
                refresh()
            }
        }
    }

    private fun markSearchHits() {
        if (searchHits.isEmpty()) return
        val names = installed.map { it.name }.toSet()
        val updated = searchHits.map { it.copy(installed = it.name in names) }
        searchHits.clear()
        searchHits.addAll(updated)
    }

    private fun appendLog(line: String) {
        logLines.add(line)
        if (logLines.size > MAX_LOG_LINES) {
            logLines.removeRange(0, logLines.size - MAX_LOG_LINES)
        }
    }

    private fun showSuccess(text: String) {
        banner = text
        bannerIsError = false
    }

    private fun showError(text: String) {
        banner = text
        bannerIsError = true
    }

    companion object {
        private const val MAX_LOG_LINES = 2_000
    }
}
