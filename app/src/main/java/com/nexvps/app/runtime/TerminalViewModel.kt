package com.nexvps.app.runtime

import android.app.Application
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class TerminalSession(val id: Int, val title: String) {
    val buffer = AnsiLineBuffer()
    var pid: Int = -1
    var fd: Int = -1
    var pfd: ParcelFileDescriptor? = null
    var output: FileOutputStream? = null
    var writer: ExecutorService? = null
    var running by mutableStateOf(true)
}

class TerminalViewModel(application: Application) : AndroidViewModel(application) {

    private val paths = RuntimePaths(application)
    private val runner = ProotRunner(paths)

    val sessions = mutableStateListOf<TerminalSession>()

    var activeId by mutableIntStateOf(-1)
        private set

    var bashReady by mutableStateOf(bashExists())
        private set

    var message by mutableStateOf<String?>(null)
        private set

    var busy by mutableStateOf(false)
        private set

    var ctrlArmed by mutableStateOf(false)
        private set

    var altArmed by mutableStateOf(false)
        private set

    private var nextId = 1
    private var cols = 80
    private var rows = 24

    val active: TerminalSession?
        get() = sessions.firstOrNull { it.id == activeId }

    private fun bashExists(): Boolean = File(paths.rootfsDir, "bin/bash").exists()

    fun selectSession(id: Int) {
        activeId = id
    }

    fun openSession() {
        message = null
        if (!paths.isRootfsInstalled()) {
            message = "Rootfs belum terpasang. Install dulu di tab More."
            return
        }
        bashReady = bashExists()
        if (!bashReady) {
            message = "bash belum terpasang. Tekan Pasang bash."
            return
        }
        runner.binaryIssue()?.let {
            message = it
            return
        }

        val session = TerminalSession(nextId, "Tab $nextId")
        nextId++
        sessions.add(session)
        activeId = session.id

        try {
            val pidOut = IntArray(1)
            val args = ProotCommand.guestArgs(paths, listOf("/bin/bash", "-l"))
            val fd = NativePty.start(
                paths.prootBinary.absolutePath,
                args.toTypedArray(),
                ProotCommand.hostEnv(paths).toTypedArray(),
                paths.runtimeDir.absolutePath,
                rows,
                cols,
                pidOut
            )
            session.fd = fd
            session.pid = pidOut[0]

            val pfd = ParcelFileDescriptor.adoptFd(fd)
            session.pfd = pfd
            session.output = FileOutputStream(pfd.fileDescriptor)
            session.writer = Executors.newSingleThreadExecutor()

            startReader(session, FileInputStream(pfd.fileDescriptor))
            startWaiter(session)
        } catch (e: Throwable) {
            session.buffer.feed("Gagal memulai shell: ${e.message}\r\n")
            session.running = false
        }
    }

    fun closeSession(id: Int) {
        val session = sessions.firstOrNull { it.id == id } ?: return
        terminate(session)
        sessions.remove(session)
        if (activeId == id) {
            activeId = sessions.lastOrNull()?.id ?: -1
        }
    }

    fun sendRaw(text: String) {
        val session = active ?: return
        if (!session.running) return
        val out = session.output ?: return
        session.writer?.execute {
            try {
                out.write(text.toByteArray(Charsets.UTF_8))
                out.flush()
            } catch (e: IOException) {
                post { session.buffer.feed("\r\n[gagal kirim: ${e.message}]\r\n") }
            }
        }
    }

    fun sendLine(text: String) {
        sendRaw(text + "\r")
    }

    /** Dipakai saat Ctrl atau Alt aktif dan pengguna mengetik satu karakter. */
    fun sendKey(ch: Char) {
        val seq = when {
            ctrlArmed -> {
                val code = ch.uppercaseChar().code - 0x40
                if (code in 1..26) code.toChar().toString() else ch.toString()
            }
            altArmed -> "\u001b$ch"
            else -> ch.toString()
        }
        ctrlArmed = false
        altArmed = false
        sendRaw(seq)
    }

    fun toggleCtrl() {
        ctrlArmed = !ctrlArmed
        if (ctrlArmed) altArmed = false
    }

    fun toggleAlt() {
        altArmed = !altArmed
        if (altArmed) ctrlArmed = false
    }

    fun resize(newCols: Int, newRows: Int) {
        if (newCols == cols && newRows == rows) return
        cols = newCols
        rows = newRows
        sessions.forEach { s ->
            if (s.running && s.fd >= 0) {
                try {
                    NativePty.resize(s.fd, rows, cols)
                } catch (e: Throwable) {
                    // Gagal resize tidak menghentikan sesi.
                }
            }
        }
    }

    fun setupBash() {
        if (busy) return
        if (!paths.isRootfsInstalled()) {
            message = "Rootfs belum terpasang. Install dulu di tab More."
            return
        }
        busy = true
        message = "Memasang bash. Butuh internet, bisa beberapa menit..."
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    // Minirootfs Alpine tidak punya resolv.conf, jadi DNS perlu diisi manual.
                    File(paths.rootfsDir, "etc/resolv.conf")
                        .writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
                }
                val result = runner
                    .run("apk update && apk add --no-cache bash", timeoutSeconds = 900)
                    .getOrThrow()
                bashReady = bashExists()
                message = if (result.exitCode == 0 && bashReady) {
                    null
                } else {
                    val reason = if (result.timedOut) "timeout" else "exit ${result.exitCode}"
                    "Pasang bash gagal ($reason):\n${result.output.takeLast(600)}"
                }
            } catch (e: Exception) {
                message = "Pasang bash gagal: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    private fun startReader(session: TerminalSession, input: FileInputStream) {
        Thread {
            val buf = ByteArray(8192)
            var pending = ByteArray(0)
            try {
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    val merged = pending + buf.copyOf(n)
                    val cut = completeUtf8Prefix(merged)
                    pending = merged.copyOfRange(cut, merged.size)
                    val text = String(merged, 0, cut, Charsets.UTF_8)
                    if (text.isNotEmpty()) {
                        post { session.buffer.feed(text) }
                    }
                }
            } catch (e: IOException) {
                // pty ditutup, pembacaan selesai
            }
        }.start()
    }

    private fun startWaiter(session: TerminalSession) {
        Thread {
            val code = NativePty.waitFor(session.pid)
            post {
                session.running = false
                session.buffer.feed("\r\n[sesi berakhir, kode $code]\r\n")
            }
        }.start()
    }

    private fun terminate(session: TerminalSession) {
        if (session.running && session.pid > 0) {
            try {
                NativePty.kill(session.pid, 1) // SIGHUP
            } catch (e: Throwable) {
                // proses mungkin sudah selesai
            }
        }
        session.writer?.shutdownNow()
        session.writer = null
        try {
            session.pfd?.close()
        } catch (e: IOException) {
            // sudah tertutup
        }
        session.pfd = null
        session.output = null
        session.fd = -1
        session.running = false
    }

    private fun post(block: () -> Unit) {
        viewModelScope.launch(Dispatchers.Main) { block() }
    }

    /** Mengembalikan jumlah byte yang sudah membentuk karakter UTF-8 utuh. */
    private fun completeUtf8Prefix(b: ByteArray): Int {
        var i = b.size - 1
        var back = 0
        while (i >= 0 && back < 3 && (b[i].toInt() and 0xC0) == 0x80) {
            i--
            back++
        }
        if (i < 0) return b.size
        val lead = b[i].toInt() and 0xFF
        val need = when {
            lead < 0x80 -> 1
            (lead and 0xE0) == 0xC0 -> 2
            (lead and 0xF0) == 0xE0 -> 3
            (lead and 0xF8) == 0xF0 -> 4
            else -> 1
        }
        return if (b.size - i >= need) b.size else i
    }

    override fun onCleared() {
        sessions.forEach { terminate(it) }
        super.onCleared()
    }
}
