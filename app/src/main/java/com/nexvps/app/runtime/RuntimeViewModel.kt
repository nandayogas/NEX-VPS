package com.nexvps.app.runtime

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RuntimeViewModel(application: Application) : AndroidViewModel(application) {

    private val paths = RuntimePaths(application)
    private val installer = RootfsInstaller(paths)
    private val runner = ProotRunner(paths)

    val logLines = mutableStateListOf<String>()

    var installed by mutableStateOf(paths.isRootfsInstalled())
        private set

    var busy by mutableStateOf(false)
        private set

    val binaryIssue: String?
        get() = runner.binaryIssue()

    fun install() = launchTask {
        val result = installer.install(::appendLog)
        result.onFailure { appendLog("GAGAL: ${it.message}") }
        installed = paths.isRootfsInstalled()
    }

    fun runTest() = launchTask {
        val command = "uname -m && cat /etc/alpine-release"
        appendLog("$ $command")
        runner.run(command).fold(
            onSuccess = { r ->
                appendLog(r.output.trimEnd().ifEmpty { "(tanpa output)" })
                appendLog(if (r.timedOut) "Timeout setelah 60 detik" else "Exit code ${r.exitCode}")
            },
            onFailure = { appendLog("GAGAL: ${it.message}") }
        )
    }

    fun removeRootfs() = launchTask {
        withContext(Dispatchers.IO) { paths.rootfsDir.deleteRecursively() }
        installed = paths.isRootfsInstalled()
        appendLog("Rootfs dihapus")
    }

    private fun launchTask(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                appendLog("Error: ${e.message}")
            } finally {
                busy = false
            }
        }
    }

    private fun appendLog(line: String) {
        viewModelScope.launch(Dispatchers.Main) { logLines.add(line) }
    }
}
