package com.nexvps.app.services

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ServiceCardState(
    val spec: ServiceSpec,
    val installed: Boolean = false,
    val running: Boolean = false,
    val pid: Int? = null,
    /** Port yang tersimpan. Dipakai saat layanan dimulai. */
    val port: Int = spec.defaultPort,
    /** Batas RAM dalam MB. 0 berarti tanpa batas. */
    val limitMb: Int = 0
)

data class ServiceUiState(
    val cards: List<ServiceCardState> = Services.ALL.map { ServiceCardState(it) },
    val busyId: String? = null,
    val message: String? = null,
    val logTitle: String? = null,
    val logText: String = ""
)

class ServiceViewModel(application: Application) : AndroidViewModel(application) {

    private val manager = ServiceManager(com.nexvps.app.runtime.RuntimePaths(application))
    private val prefs = application.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(ServiceUiState())
    val state: StateFlow<ServiceUiState> = _state.asStateFlow()

    /** Membaca status dari PID dan cmdline. Hanya membaca, tidak mengubah apa pun. */
    fun refresh() {
        viewModelScope.launch {
            val cards = withContext(Dispatchers.IO) {
                Services.ALL.map { spec ->
                    val st = manager.status(spec)
                    ServiceCardState(
                        spec = spec,
                        installed = manager.isInstalled(spec),
                        running = st.running,
                        pid = st.pid,
                        port = portOf(spec),
                        limitMb = manager.readLimitMb(spec)
                    )
                }
            }
            _state.update { it.copy(cards = cards) }
        }
    }

    fun start(id: String) = runOperation(id, "Memulai") { spec ->
        manager.start(spec, portOf(spec)).getOrThrow()
        SandboxService.acquire(getApplication(), spec.id)
    }

    fun stop(id: String) = runOperation(id, "Menghentikan") { spec ->
        manager.stop(spec).getOrThrow()
        SandboxService.release(getApplication(), spec.id)
    }

    fun restart(id: String) = runOperation(id, "Memulai ulang") { spec ->
        manager.stop(spec).getOrThrow()
        SandboxService.release(getApplication(), spec.id)
        manager.start(spec, portOf(spec)).getOrThrow()
        SandboxService.acquire(getApplication(), spec.id)
    }

    /** Menyimpan batas RAM. Watchdog membacanya saat berikutnya berjalan. */
    fun saveLimit(id: String, text: String) {
        val spec = specOf(id) ?: return
        val mb = MemoryLimit.parseMb(text)
        if (mb == null) {
            _state.update {
                it.copy(message = "Batas RAM harus 0 (tanpa batas) atau ${MemoryLimit.MIN_MB}-${MemoryLimit.MAX_MB} MB.")
            }
            return
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { manager.writeLimitMb(spec, mb) }
            _state.update {
                it.copy(message = if (mb == 0) "Batas RAM ${spec.title} dihapus." else "Batas RAM ${spec.title} $mb MB.")
            }
            refresh()
        }
    }

    /** Menyimpan port. Perubahan berlaku saat layanan dimulai berikutnya. */
    fun savePort(id: String, text: String) {
        val spec = specOf(id) ?: return
        val port = ServiceConfig.parsePort(text)
        if (port == null) {
            _state.update {
                it.copy(message = "Port harus antara ${ServiceConfig.MIN_PORT} dan ${ServiceConfig.MAX_PORT}.")
            }
            return
        }
        prefs.edit().putInt(portKey(spec), port).apply()
        _state.update {
            it.copy(message = "Port ${spec.title} disimpan: $port. Berlaku saat layanan dimulai.")
        }
        refresh()
    }

    fun showLog(id: String) {
        val spec = specOf(id) ?: return
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { manager.readLog(spec) }
            _state.update {
                it.copy(
                    logTitle = "${spec.title} · log",
                    logText = text.ifEmpty { "Belum ada log." }
                )
            }
        }
    }

    fun closeLog() {
        _state.update { it.copy(logTitle = null, logText = "") }
    }

    private fun runOperation(
        id: String,
        label: String,
        work: suspend (ServiceSpec) -> Unit
    ) {
        val spec = specOf(id) ?: return
        if (_state.value.busyId != null) return
        _state.update { it.copy(busyId = id, message = "$label ${spec.title}...") }
        viewModelScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { work(spec) } }
            _state.update {
                it.copy(
                    busyId = null,
                    message = result.fold(
                        onSuccess = { "${spec.title}: selesai ($label)." },
                        onFailure = { "${spec.title} gagal: ${it.message}" }
                    )
                )
            }
            refresh()
        }
    }

    private fun specOf(id: String): ServiceSpec? = Services.ALL.firstOrNull { it.id == id }

    private fun portOf(spec: ServiceSpec): Int = prefs.getInt(portKey(spec), spec.defaultPort)

    private fun portKey(spec: ServiceSpec) = "port_${spec.id}"

    companion object {
        private const val PREFS = "nex_services"
    }
}
