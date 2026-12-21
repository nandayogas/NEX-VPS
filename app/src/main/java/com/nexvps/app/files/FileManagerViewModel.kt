package com.nexvps.app.files

import android.app.Application
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexvps.app.runtime.RuntimePaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

data class StorageInfo(
    val totalBytes: Long,
    val freeBytes: Long,
    val rootfsUsedBytes: Long,
    val measuredAt: Long
)

data class ClipItem(val guestPath: String, val move: Boolean)

class FileManagerViewModel(application: Application) : AndroidViewModel(application) {

    private val paths = RuntimePaths(application)
    private val fs = GuestFileSystem(paths.rootfsDir)
    private val guest = fs.path

    private val resolver get() = getApplication<Application>().contentResolver

    var rootfsReady by mutableStateOf(paths.isRootfsInstalled())
        private set

    var currentPath by mutableStateOf("/")
        private set

    var entries by mutableStateOf<List<GuestEntry>>(emptyList())
        private set

    var showHidden by mutableStateOf(false)
        private set

    var loading by mutableStateOf(false)
        private set

    var busy by mutableStateOf(false)
        private set

    var measuring by mutableStateOf(false)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    var notice by mutableStateOf<String?>(null)
        private set

    var clip by mutableStateOf<ClipItem?>(null)
        private set

    var storage by mutableStateOf<StorageInfo?>(null)
        private set

    // Editor teks. Saat editingPath bukan null, layar file manager menampilkan editor.
    var editingPath by mutableStateOf<String?>(null)
        private set

    var editorText by mutableStateOf("")
        private set

    var editorStatus by mutableStateOf("")
        private set

    private var editorSaved = ""

    private var pendingExportPath: String? = null

    val editorDirty: Boolean
        get() = editingPath != null && editorText != editorSaved

    /** Dipanggil setiap layar Files tampil. Daftar dimuat ulang karena isi rootfs bisa berubah dari terminal. */
    fun onEnter() {
        rootfsReady = paths.isRootfsInstalled()
        if (rootfsReady) refresh()
    }

    fun refresh() {
        if (!rootfsReady) return
        val dir = currentPath
        viewModelScope.launch {
            loading = true
            val result = withContext(Dispatchers.IO) { fs.listDir(dir, showHidden) }
            result
                .onSuccess {
                    if (dir == currentPath) {
                        entries = it
                        error = null
                    }
                }
                .onFailure {
                    if (dir == currentPath) {
                        error = "Gagal membaca folder $dir: ${it.message}"
                    }
                }
            loading = false
        }
    }

    fun openDir(path: String) {
        currentPath = guest.normalize(path)
        entries = emptyList()
        refresh()
    }

    fun goUp() = openDir(guest.parentOf(currentPath))

    fun toggleHidden() {
        showHidden = !showHidden
        refresh()
    }

    fun newFolder(name: String) =
        runOp("Buat folder", "Folder \"$name\" dibuat") { fs.mkdir(currentPath, name) }

    fun newFile(name: String) =
        runOp("Buat file", "File \"$name\" dibuat") { fs.createFile(currentPath, name) }

    fun rename(entry: GuestEntry, newName: String) =
        runOp("Ganti nama", "Diganti menjadi \"$newName\"") { fs.rename(entry.guestPath, newName) }

    fun delete(entry: GuestEntry) =
        runOp("Hapus", "\"${entry.name}\" dihapus") { fs.delete(entry.guestPath) }

    fun chmod(entry: GuestEntry, mode: Int) =
        runOp("Ubah izin", "Izin \"${entry.name}\" menjadi ${"%o".format(mode)}") {
            fs.chmod(entry.guestPath, mode)
        }

    fun setClipboard(entry: GuestEntry, move: Boolean) {
        clip = ClipItem(entry.guestPath, move)
        notice = if (move) {
            "Siap dipindah: ${entry.name}. Buka folder tujuan lalu tekan Tempel."
        } else {
            "Siap disalin: ${entry.name}. Buka folder tujuan lalu tekan Tempel."
        }
        error = null
    }

    fun clearClipboard() {
        clip = null
    }

    fun paste() {
        val item = clip ?: return
        val dir = currentPath
        val name = guest.nameOf(item.guestPath)
        if (item.move) {
            runOp("Pindah", "\"$name\" dipindah ke $dir", onDone = { clip = null }) {
                fs.move(item.guestPath, dir)
            }
        } else {
            runOp("Salin", "\"$name\" disalin ke $dir") { fs.copy(item.guestPath, dir) }
        }
    }

    // ---- Editor ----

    fun openEditor(entry: GuestEntry) {
        if (entry.kind != GuestEntry.Kind.FILE) {
            error = "Hanya file biasa yang bisa dibuka di editor."
            return
        }
        viewModelScope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { fs.readText(entry.guestPath) }
            result
                .onSuccess {
                    editingPath = entry.guestPath
                    editorText = it
                    editorSaved = it
                    editorStatus = "Dibuka"
                    error = null
                }
                .onFailure { error = it.message }
            busy = false
        }
    }

    fun onEditorTextChange(text: String) {
        editorText = text
    }

    fun saveEditor() {
        val path = editingPath ?: return
        val text = editorText
        viewModelScope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { fs.writeText(path, text) }
            result
                .onSuccess {
                    editorSaved = text
                    editorStatus = "Tersimpan"
                    error = null
                }
                .onFailure {
                    editorStatus = "Gagal menyimpan"
                    error = it.message
                }
            busy = false
        }
    }

    fun closeEditor() {
        editingPath = null
        editorText = ""
        editorSaved = ""
        editorStatus = ""
    }

    // ---- Unggah dan unduh (Storage Access Framework, tanpa izin penyimpanan tambahan) ----

    fun importFrom(uri: Uri) {
        val dir = currentPath
        runOp("Unggah", "Berkas diunggah ke $dir") {
            val name = displayName(uri)?.let(::sanitize) ?: "unggahan-${System.currentTimeMillis()}"
            val input = resolver.openInputStream(uri)
                ?: throw IOException("Tidak bisa membuka berkas yang dipilih")
            input.use { fs.importStream(dir, name, it) }
        }
    }

    fun prepareExport(entry: GuestEntry) {
        if (entry.kind != GuestEntry.Kind.FILE) {
            error = "Hanya file biasa yang bisa diunduh."
            return
        }
        pendingExportPath = entry.guestPath
    }

    fun cancelExport() {
        pendingExportPath = null
    }

    fun exportTo(uri: Uri) {
        val path = pendingExportPath ?: return
        pendingExportPath = null
        runOp("Unduh", "Berkas disimpan") {
            val output = resolver.openOutputStream(uri)
                ?: throw IOException("Tidak bisa membuat berkas tujuan")
            output.use { fs.copyOut(path, it) }
        }
    }

    // ---- Penyimpanan ----

    /** Ukuran rootfs dihitung dengan menelusuri berkas, jadi hanya dijalankan saat diminta. */
    fun refreshStorage() {
        if (!rootfsReady || measuring) return
        viewModelScope.launch {
            measuring = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val used = fs.usedBytes().getOrThrow()
                    val stat = StatFs(paths.runtimeDir.absolutePath)
                    StorageInfo(stat.totalBytes, stat.availableBytes, used, System.currentTimeMillis())
                }
            }
            result
                .onSuccess {
                    storage = it
                    error = null
                }
                .onFailure { error = "Gagal membaca penyimpanan: ${it.message}" }
            measuring = false
        }
    }

    // ---- internal ----

    private fun runOp(
        label: String,
        successMessage: String? = null,
        onDone: () -> Unit = {},
        block: () -> Result<Unit>
    ) {
        if (!rootfsReady) {
            error = "Rootfs belum terpasang. Install dulu di tab More."
            return
        }
        viewModelScope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) {
                try {
                    block()
                } catch (e: Exception) {
                    Result.failure<Unit>(e)
                }
            }
            result
                .onSuccess {
                    error = null
                    notice = successMessage
                    onDone()
                }
                .onFailure {
                    notice = null
                    error = "$label gagal: ${it.message ?: it.javaClass.simpleName}"
                }
            busy = false
            refresh()
        }
    }

    private fun displayName(uri: Uri): String? =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun sanitize(name: String): String? =
        name.replace('/', '_').trim().ifEmpty { null }
}
