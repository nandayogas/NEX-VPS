package com.nexvps.app.monitor

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class MonitorUiState(
    val system: SystemSnapshot? = null,
    val processes: List<GuestProcess> = emptyList(),
    val message: String? = null
) {
    val guestRunning: Boolean get() = processes.any { it.isGuestRuntime }

    val guestRssKb: Long get() = processes.sumOf { it.rssKb }

    /** Umur proses PRoot tertua, dihitung dari selisih uptime perangkat dan waktu start proses. */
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
                _state.update { it.copy(system = sys, processes = procs) }
            }
        }
    }

    fun terminate(pid: Int) {
        viewModelScope.launch {
            val result = lock.withLock {
                withContext(Dispatchers.IO) { processes.terminate(pid) }
            }
            val msg = result.fold(
                onSuccess = { "Proses $pid dikirim sinyal berhenti" },
                onFailure = { "Gagal menghentikan proses $pid: ${it.message}" }
            )
            _state.update { it.copy(message = msg) }
            refresh()
        }
    }

    fun terminateAllGuest() {
        viewModelScope.launch {
            val msg = lock.withLock {
                withContext(Dispatchers.IO) {
                    val targets = processes.list().filter { !it.isSelf }
                    val failed = targets.count { processes.terminate(it.pid).isFailure }
                    val ok = targets.size - failed
                    "$ok proses dihentikan" + if (failed > 0) ", $failed gagal" else ""
                }
            }
            _state.update { it.copy(message = msg) }
            refresh()
        }
    }
}
