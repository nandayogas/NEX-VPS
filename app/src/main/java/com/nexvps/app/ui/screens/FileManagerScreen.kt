package com.nexvps.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.item
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexvps.app.files.FileManagerViewModel
import com.nexvps.app.files.GuestEntry
import com.nexvps.app.files.GuestFileSystem
import com.nexvps.app.ui.theme.StatusRunning
import com.nexvps.app.ui.theme.StatusStopped
import com.nexvps.app.ui.theme.SurfaceDark
import com.nexvps.app.ui.theme.SurfaceVariantDark
import com.nexvps.app.ui.theme.TextMuted
import com.nexvps.app.ui.theme.TextPrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed class FileDialog {
    object NewFolder : FileDialog()
    object NewFile : FileDialog()
    data class Rename(val entry: GuestEntry) : FileDialog()
    data class Delete(val entry: GuestEntry) : FileDialog()
    data class Chmod(val entry: GuestEntry) : FileDialog()
}

@Composable
fun FileManagerScreen(viewModel: FileManagerViewModel = viewModel()) {
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importFrom(uri)
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) viewModel.exportTo(uri) else viewModel.cancelExport()
    }

    LaunchedEffect(Unit) { viewModel.onEnter() }

    if (viewModel.editingPath != null) {
        FileEditor(viewModel)
    } else {
        Browser(
            viewModel = viewModel,
            onImport = { importLauncher.launch(arrayOf("*/*")) },
            onDownload = { entry ->
                viewModel.prepareExport(entry)
                exportLauncher.launch(entry.name)
            }
        )
    }
}

@Composable
private fun Browser(
    viewModel: FileManagerViewModel,
    onImport: () -> Unit,
    onDownload: (GuestEntry) -> Unit
) {
    var dialog by remember { mutableStateOf<FileDialog?>(null) }
    var newMenu by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Files",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Text(text = "Filesystem Alpine ARM64 (root guest /)", color = TextMuted)

        if (!viewModel.rootfsReady) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Text(
                    text = "Rootfs belum terpasang. Pasang lewat tab More, lalu tekan Install.",
                    color = StatusStopped,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            BrowserContent(
                viewModel = viewModel,
                onImport = onImport,
                onDownload = onDownload,
                onOpenDialog = { dialog = it },
                newMenu = newMenu,
                onNewMenuChange = { newMenu = it }
            )
        }
    }

    dialog?.let { d ->
        when (d) {
            FileDialog.NewFolder -> NameDialog(
                title = "Folder baru",
                initial = "",
                onDismiss = { dialog = null },
                onConfirm = { viewModel.newFolder(it) }
            )
            FileDialog.NewFile -> NameDialog(
                title = "File baru",
                initial = "",
                onDismiss = { dialog = null },
                onConfirm = { viewModel.newFile(it) }
            )
            is FileDialog.Rename -> NameDialog(
                title = "Ganti nama",
                initial = d.entry.name,
                onDismiss = { dialog = null },
                onConfirm = { viewModel.rename(d.entry, it) }
            )
            is FileDialog.Delete -> ConfirmDeleteDialog(
                entry = d.entry,
                onDismiss = { dialog = null },
                onConfirm = { viewModel.delete(d.entry) }
            )
            is FileDialog.Chmod -> ChmodDialog(
                entry = d.entry,
                onDismiss = { dialog = null },
                onConfirm = { viewModel.chmod(d.entry, it) }
            )
        }
    }
}

@Composable
private fun BrowserContent(
    viewModel: FileManagerViewModel,
    onImport: () -> Unit,
    onDownload: (GuestEntry) -> Unit,
    onOpenDialog: (FileDialog) -> Unit,
    newMenu: Boolean,
    onNewMenuChange: (Boolean) -> Unit
) {
    // Breadcrumb
    val segments = viewModel.currentPath.split('/').filter { it.isNotEmpty() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = { viewModel.openDir("/") }) { Text("/") }
        segments.forEachIndexed { i, seg ->
            val target = "/" + segments.take(i + 1).joinToString("/")
            TextButton(onClick = { viewModel.openDir(target) }) { Text(seg) }
        }
    }

    // Toolbar
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { viewModel.goUp() },
            enabled = viewModel.currentPath != "/" && !viewModel.busy
        ) { Text("Naik") }

        Box {
            Button(onClick = { onNewMenuChange(true) }, enabled = !viewModel.busy) { Text("Baru") }
            DropdownMenu(expanded = newMenu, onDismissRequest = { onNewMenuChange(false) }) {
                DropdownMenuItem(
                    text = { Text("Folder") },
                    onClick = {
                        onNewMenuChange(false)
                        onOpenDialog(FileDialog.NewFolder)
                    }
                )
                DropdownMenuItem(
                    text = { Text("File") },
                    onClick = {
                        onNewMenuChange(false)
                        onOpenDialog(FileDialog.NewFile)
                    }
                )
            }
        }

        OutlinedButton(onClick = onImport, enabled = !viewModel.busy) { Text("Unggah") }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { viewModel.toggleHidden() }) {
            Text(if (viewModel.showHidden) "Sembunyikan titik" else "Tampilkan titik")
        }
        OutlinedButton(onClick = { viewModel.refresh() }) { Text("Segarkan") }
    }

    // Clipboard salin/pindah
    viewModel.clip?.let { clip ->
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = SurfaceVariantDark)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = (if (clip.move) "Pindah: " else "Salin: ") + clip.guestPath,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { viewModel.paste() }, enabled = !viewModel.busy) {
                        Text("Tempel ke sini")
                    }
                    TextButton(onClick = { viewModel.clearClipboard() }) { Text("Batal") }
                }
            }
        }
    }

    // Penyimpanan
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = "Penyimpanan", fontWeight = FontWeight.SemiBold)
            val s = viewModel.storage
            if (s == null) {
                Text(text = "Belum dihitung", color = TextMuted)
            } else {
                Text(text = "Ukuran rootfs Linux: ${formatBytes(s.rootfsUsedBytes)}")
                Text(
                    text = "Ruang kosong aplikasi: ${formatBytes(s.freeBytes)} dari ${formatBytes(s.totalBytes)}",
                    color = TextMuted
                )
            }
            OutlinedButton(
                onClick = { viewModel.refreshStorage() },
                enabled = !viewModel.measuring
            ) {
                Text(if (viewModel.measuring) "Menghitung..." else "Hitung ulang")
            }
        }
    }

    viewModel.error?.let { msg ->
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = SurfaceDark)
        ) {
            Text(text = msg, color = StatusStopped, modifier = Modifier.padding(12.dp))
        }
    }
    viewModel.notice?.let { Text(text = it, color = StatusRunning) }

    if (viewModel.loading || viewModel.busy) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfaceDark, RoundedCornerShape(12.dp))
    ) {
        if (viewModel.entries.isEmpty() && !viewModel.loading) {
            item {
                Text(
                    text = "Folder kosong",
                    color = TextMuted,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
        items(viewModel.entries, key = { it.guestPath }) { entry ->
            EntryWithMenu(
                entry = entry,
                onOpenDir = { viewModel.openDir(entry.guestPath) },
                onOpenEditor = { viewModel.openEditor(entry) },
                onDialog = onOpenDialog,
                onDownload = onDownload,
                onClipboard = { move -> viewModel.setClipboard(entry, move) }
            )
        }
    }
}

@Composable
private fun EntryWithMenu(
    entry: GuestEntry,
    onOpenDir: () -> Unit,
    onOpenEditor: () -> Unit,
    onDialog: (FileDialog) -> Unit,
    onDownload: (GuestEntry) -> Unit,
    onClipboard: (Boolean) -> Unit
) {
    var menuOpen by remember(entry.guestPath) { mutableStateOf(false) }
    Box {
        EntryRow(
            entry = entry,
            onClick = {
                if (entry.kind == GuestEntry.Kind.DIR) onOpenDir() else onOpenEditor()
            },
            onLongClick = { menuOpen = true }
        )
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            if (entry.kind == GuestEntry.Kind.FILE) {
                DropdownMenuItem(
                    text = { Text("Buka di editor") },
                    onClick = {
                        menuOpen = false
                        onOpenEditor()
                    }
                )
            }
            DropdownMenuItem(
                text = { Text("Ganti nama") },
                onClick = {
                    menuOpen = false
                    onDialog(FileDialog.Rename(entry))
                }
            )
            DropdownMenuItem(
                text = { Text("Salin") },
                onClick = {
                    menuOpen = false
                    onClipboard(false)
                }
            )
            DropdownMenuItem(
                text = { Text("Pindah") },
                onClick = {
                    menuOpen = false
                    onClipboard(true)
                }
            )
            DropdownMenuItem(
                text = { Text("Izin") },
                onClick = {
                    menuOpen = false
                    onDialog(FileDialog.Chmod(entry))
                }
            )
            if (entry.kind == GuestEntry.Kind.FILE) {
                DropdownMenuItem(
                    text = { Text("Unduh ke Android") },
                    onClick = {
                        menuOpen = false
                        onDownload(entry)
                    }
                )
            }
            DropdownMenuItem(
                text = { Text("Hapus", color = StatusStopped) },
                onClick = {
                    menuOpen = false
                    onDialog(FileDialog.Delete(entry))
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(entry: GuestEntry, onClick: () -> Unit, onLongClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val (badge, badgeColor) = when (entry.kind) {
            GuestEntry.Kind.DIR -> "D" to MaterialTheme.colorScheme.primary
            GuestEntry.Kind.FILE -> "F" to TextMuted
            GuestEntry.Kind.OTHER -> "?" to TextMuted
        }
        Text(
            text = badge,
            color = badgeColor,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(24.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            val label = if (entry.linkTarget != null) "${entry.name} → ${entry.linkTarget}" else entry.name
            Text(
                text = label,
                color = if (entry.brokenLink) StatusStopped else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val parts = buildList {
                add(GuestFileSystem.symbolic(entry.mode) + " " + "%04o".format(entry.mode))
                if (entry.kind != GuestEntry.Kind.DIR) add(formatBytes(entry.size))
                add(SimpleDateFormat("dd MMM yyyy HH:mm", Locale("id", "ID")).format(Date(entry.modifiedMillis)))
                if (entry.brokenLink) add("link putus")
            }
            Text(
                text = parts.joinToString("  ·  "),
                color = TextMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("Nama") }
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(name.trim())
                    onDismiss()
                },
                enabled = name.isNotBlank()
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun ConfirmDeleteDialog(entry: GuestEntry, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hapus \"${entry.name}\"?") },
        text = {
            Text(
                if (entry.kind == GuestEntry.Kind.DIR) {
                    "Folder dan seluruh isinya akan dihapus permanen dari rootfs."
                } else {
                    "File akan dihapus permanen dari rootfs."
                }
            )
        },
        confirmButton = {
            TextButton(onClick = {
                onConfirm()
                onDismiss()
            }) { Text("Hapus", color = StatusStopped) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun ChmodDialog(entry: GuestEntry, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    var text by remember { mutableStateOf("%o".format(entry.mode and 0x1FF)) }
    val parsed = text.toIntOrNull(8)?.takeIf { it in 0..0x1FF }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Izin \"${entry.name}\"") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { v ->
                        if (v.length <= 4 && v.all { it in '0'..'7' }) {
                            text = v
                        }
                    },
                    singleLine = true,
                    isError = text.isNotEmpty() && parsed == null,
                    label = { Text("Mode oktal (contoh 755)") }
                )
                Text(
                    text = parsed?.let { GuestFileSystem.symbolic(it) } ?: "Masukkan oktal 0 sampai 777",
                    color = TextMuted,
                    fontFamily = FontFamily.Monospace
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    parsed?.let { onConfirm(it) }
                    onDismiss()
                },
                enabled = parsed != null
            ) { Text("Terapkan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun FileEditor(viewModel: FileManagerViewModel) {
    var confirmClose by remember { mutableStateOf(false) }
    val close: () -> Unit = {
        if (viewModel.editorDirty) {
            confirmClose = true
        } else {
            viewModel.closeEditor()
        }
    }
    BackHandler(onBack = close)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = viewModel.editingPath.orEmpty(),
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (viewModel.editorDirty) "Belum disimpan" else viewModel.editorStatus,
            color = if (viewModel.editorDirty) StatusStopped else TextMuted
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { viewModel.saveEditor() },
                enabled = viewModel.editorDirty && !viewModel.busy
            ) { Text("Simpan") }
            OutlinedButton(onClick = close) { Text("Tutup") }
        }
        OutlinedTextField(
            value = viewModel.editorText,
            onValueChange = { viewModel.onEditorTextChange(it) },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            textStyle = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                color = TextPrimary
            )
        )
    }

    if (confirmClose) {
        AlertDialog(
            onDismissRequest = { confirmClose = false },
            title = { Text("Tutup tanpa menyimpan?") },
            text = { Text("Perubahan yang belum disimpan akan hilang.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClose = false
                    viewModel.closeEditor()
                }) { Text("Tutup", color = StatusStopped) }
            },
            dismissButton = { TextButton(onClick = { confirmClose = false }) { Text("Batal") } }
        )
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
}
