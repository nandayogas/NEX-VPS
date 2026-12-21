package com.nexvps.app.monitor

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Jumlah sampel yang disimpan untuk grafik sparkline. */
private const val HISTORY_SIZE = 60

/** Jeda sebelum SIGKILL, memberi shell kesempatan keluar sendiri setelah SIGHUP. */
private const val GRACE_MS = 1_500L

data class MonitorUiState(
    val system: SystemSnapshot? = null,
    val processes: List<GuestProcess> = emptyList(),
    val cpuHistory: List<Double> = emptyList(),
    val ramHistory: List<Double> = emptyList(),
    val message: String? = null
) {
    val guestRunning: Boolean get() = processes.any { it.isGuestRuntime }

    val guestRssKb: Long get() = processes.sumOf { it.rssKb }

    /** Jumlah CPU% semua proses NEX VPS. Null bila belum ada sampel kedua. */
    val guestCpuPercent: Double? get() {
        val values = processes.mapNotNull { it.cpuPercent }
        return if (values.isEmpty()) null else values.sum()
    }

    /** Umur proses PRoot tertua. */
    val guestUptimeSec: Double? get() {
        val up = system?.deviceUptimeSec ?: return null
        val oldest = processes.filter { it.isGuestRuntime }.minOfOrNull { it.startTicks } ?: return null
        return (up - oldest / ProcParsers.TICKS_PER_SEC).coerceAtLeast(0.0)
    }
}

class MonitorViewModel(application: Application) : AndroidViewModel(application) {

    private val sampler = SystemSampler(application)
    private val processes = ProcessMonitor()
    private val lock = Mutex()

    private val _state = MutableStateFlow(MonitorUiState())
    val state: StateFlow<MonitorUiState> = _state.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            lock.withLock {
                val (sys, procs) = withContext(Dispatchers.IO) { sampler.sample() to processes.list() }
                _state.update { prev ->
                    val total = sys.memTotalKb
                    val avail = sys.memAvailableKb
                    val ramPct = if (total != null && avail != null && total > 0) {
                        (total - avail).toDouble() / total * 100.0
                    } else {
                        null
                    }
                    val cpu = sys.cpuPercent
                    prev.copy(
                        system = sys,
                        processes = procs,
                        cpuHistory = (prev.cpuHistory + listOfNotNull(cpu)).takeLast(HISTORY_SIZE),
                        ramHistory = (prev.ramHistory + listOfNotNull(ramPct)).takeLast(HISTORY_SIZE)
                    )
                }
            }
        }
    }

    fun terminate(pid: Int) {
        viewModelScope.launch {
            val result = lock.withLock {
                withContext(Dispatchers.IO) { processes.terminate(pid) }
            }
            val msg = result.fold(
                onSuccess = { "Proses $pid diminta berhenti" },
                onFailure = { "Gagal menghentikan proses $pid: ${it.message}" }
            )
            _state.update { it.copy(message = msg) }
            refresh()

            delay(GRACE_MS)
            lock.withLock {
                withContext(Dispatchers.IO) { processes.forceKill(pid) }
            }
            refresh()
        }
    }

    fun terminateAllGuest() {
        viewModelScope.launch {
            val targets = lock.withLock {
                withContext(Dispatchers.IO) {
                    processes.list().filter { !it.isSelf }.map { it.pid }
                }
            }
            val failed = lock.withLock {
                withContext(Dispatchers.IO) { targets.count { processes.terminate(it).isFailure } }
            }
            val ok = targets.size - failed
            _state.update {
                it.copy(message = "$ok proses diminta berhenti" + if (failed > 0) ", $failed gagal" else "")
            }
            refresh()

            delay(GRACE_MS)
            lock.withLock {
                withContext(Dispatchers.IO) { targets.forEach { processes.forceKill(it) } }
            }
            refresh()
        }
    }
}
