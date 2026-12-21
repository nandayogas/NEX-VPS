package com.nexvps.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexvps.app.packages.ApkAction
import com.nexvps.app.packages.ApkCommands
import com.nexvps.app.packages.PackageViewModel
import com.nexvps.app.packages.PendingAction
import com.nexvps.app.packages.ServerPackages
import com.nexvps.app.runtime.RuntimeConfig
import com.nexvps.app.ui.theme.Accent
import com.nexvps.app.ui.theme.StatusRunning
import com.nexvps.app.ui.theme.StatusStopped
import com.nexvps.app.ui.theme.SurfaceDark
import com.nexvps.app.ui.theme.TextMuted
import com.nexvps.app.ui.theme.TextPrimary

private val TABS = listOf("Cari", "Terpasang", "Log")
private const val LOG_VIEW_LINES = 300

/**
 * Package manager Alpine (apk). Semua data berasal dari apk di dalam rootfs. Tidak ada daftar paket contoh.
 */
@Composable
fun PackageScreen(viewModel: PackageViewModel = viewModel()) {
    var tab by rememberSaveable { mutableStateOf(0) }

    LaunchedEffect(Unit) { viewModel.refresh() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Paket Alpine",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
        }
        item { StatusCard(viewModel) }
        item { ActionRow(viewModel) }
        viewModel.banner?.let { text ->
            item {
                Text(
                    text = text,
                    color = if (viewModel.bannerIsError) StatusStopped else StatusRunning
                )
            }
        }
        item {
            TabRow(
                selectedTabIndex = tab,
                containerColor = Color.Transparent,
                contentColor = Accent
            ) {
                TABS.forEachIndexed { index, title ->
                    Tab(
                        selected = tab == index,
                        onClick = { tab = index },
                        text = { Text(title) }
                    )
                }
            }
        }
        when (tab) {
            0 -> {
                serverSection(viewModel)
                searchSection(viewModel)
            }
            1 -> installedSection(viewModel)
            else -> logSection(viewModel)
        }
    }

    viewModel.pending?.let { pending ->
        ConfirmDialog(
            pending = pending,
            onConfirm = viewModel::confirmPending,
            onCancel = viewModel::cancelPending
        )
    }
    viewModel.openedLog?.let { (name, text) ->
        LogDialog(name = name, text = text, onClose = viewModel::closeLog)
    }
}

@Composable
private fun StatusCard(vm: PackageViewModel) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (vm.ready) "Rootfs Alpine ${RuntimeConfig.ALPINE_VERSION} terpasang" else "Rootfs belum terpasang",
                fontWeight = FontWeight.SemiBold
            )
            if (!vm.ready) {
                Text(
                    text = "Install dulu di tab More. Paket hanya bisa dikelola setelah rootfs ada.",
                    color = StatusStopped
                )
            }
            Text(text = "Arsitektur: ${vm.architecture ?: "tidak terbaca"}", color = TextMuted)
            vm.architecture?.let { arch ->
                if (arch != "aarch64") {
                    Text(
                        text = "Arsitektur ini bukan aarch64. Paket ARM64 mungkin tidak tersedia.",
                        color = StatusStopped
                    )
                }
            }
            Text(text = "Paket terpasang: ${vm.installed.size}", color = TextMuted)
            Text(text = "Repositori:", color = TextMuted)
            if (vm.repositories.isEmpty()) {
                Text(text = "Tidak ada repositori terbaca", color = TextMuted)
            }
            vm.repositories.forEach { repo ->
                Text(
                    text = repo,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = TextPrimary
                )
            }
        }
    }
}

@Composable
private fun ActionRow(vm: PackageViewModel) {
    val enabled = vm.ready && !vm.busy
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = vm::updateIndex,
                enabled = enabled,
                modifier = Modifier.weight(1f)
            ) {
                Text("Perbarui indeks")
            }
            OutlinedButton(
                onClick = vm::requestUpgradeAll,
                enabled = enabled,
                modifier = Modifier.weight(1f)
            ) {
                Text("Tingkatkan semua")
            }
        }
        if (vm.busy) {
            val fraction = vm.progress
            if (fraction != null) {
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            vm.operationLabel?.let { Text(text = "Sedang berjalan: $it", color = TextMuted) }
        }
    }
}

/** Paket server Fase 7. Status dibaca dari daftar paket terpasang, bukan dari data contoh. */
private fun LazyListScope.serverSection(vm: PackageViewModel) {
    item {
        Text(text = "Paket server", fontWeight = FontWeight.SemiBold)
    }
    item {
        Text(
            text = "Dipasang lewat apk. Setiap perubahan tetap menampilkan pratinjau dulu.",
            color = TextMuted,
            fontSize = 12.sp
        )
    }
    item {
        Button(
            onClick = vm::requestInstallServerPackages,
            enabled = vm.ready && !vm.busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Pasang semua paket server")
        }
    }
    items(ServerPackages.ALL, key = { it.name }) { pkg ->
        val installed = vm.installed.firstOrNull { it.name == pkg.name }
        PackageCard(
            name = pkg.name,
            version = installed?.version ?: "",
            detail = pkg.title,
            installed = installed != null,
            isProtected = false,
            actionEnabled = vm.ready && !vm.busy,
            onInstall = { vm.requestInstall(pkg.name) },
            onRemove = { vm.requestRemove(pkg.name) }
        )
    }
}

private fun LazyListScope.searchSection(vm: PackageViewModel) {
    item {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = vm.searchQuery,
                onValueChange = { vm.searchQuery = it },
                singleLine = true,
                placeholder = { Text("contoh: nginx") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { vm.search() }),
                modifier = Modifier.weight(1f)
            )
            Button(onClick = vm::search, enabled = vm.ready) {
                Text("Cari")
            }
        }
    }
    vm.searchStatus?.let { status ->
        item { Text(text = status, color = TextMuted) }
    }
    items(vm.searchHits, key = { "${it.name}-${it.version}" }) { hit ->
        PackageCard(
            name = hit.name,
            version = hit.version,
            detail = hit.description,
            installed = hit.installed,
            isProtected = hit.name in ApkCommands.PROTECTED,
            actionEnabled = vm.ready && !vm.busy,
            onInstall = { vm.requestInstall(hit.name) },
            onRemove = { vm.requestRemove(hit.name) }
        )
    }
}

private fun LazyListScope.installedSection(vm: PackageViewModel) {
    item {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = vm.installedFilter,
                onValueChange = { vm.installedFilter = it },
                singleLine = true,
                placeholder = { Text("Filter nama paket") },
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(onClick = vm::refresh) {
                Text("Segarkan")
            }
        }
    }
    val query = vm.installedFilter.trim()
    val filtered = vm.installed.filter { query.isEmpty() || it.name.contains(query, ignoreCase = true) }
    item {
        Text(text = "${filtered.size} dari ${vm.installed.size} paket", color = TextMuted)
    }
    items(filtered, key = { it.name }) { pkg ->
        PackageCard(
            name = pkg.name,
            version = pkg.version,
            detail = pkg.origin?.let { "Asal: $it" },
            installed = true,
            isProtected = pkg.name in ApkCommands.PROTECTED,
            actionEnabled = vm.ready && !vm.busy,
            onInstall = null,
            onRemove = { vm.requestRemove(pkg.name) }
        )
    }
}

private fun LazyListScope.logSection(vm: PackageViewModel) {
    item {
        Text(text = "Log operasi sesi ini", fontWeight = FontWeight.SemiBold)
    }
    item {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark, RoundedCornerShape(12.dp))
                .padding(12.dp)
        ) {
            if (vm.logLines.isEmpty()) {
                Text(text = "Belum ada operasi di sesi ini.", color = TextMuted)
            }
            vm.logLines.takeLast(LOG_VIEW_LINES).forEach { line ->
                Text(
                    text = line,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = TextPrimary
                )
            }
        }
    }
    item {
        Text(text = "Riwayat log (${vm.logFiles.size})", fontWeight = FontWeight.SemiBold)
    }
    if (vm.logFiles.isEmpty()) {
        item { Text(text = "Belum ada berkas log tersimpan.", color = TextMuted) }
    }
    items(vm.logFiles, key = { it.name }) { file ->
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = file.name,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = { vm.openLog(file) }) {
                    Text("Buka")
                }
            }
        }
    }
}

@Composable
private fun PackageCard(
    name: String,
    version: String,
    detail: String?,
    installed: Boolean,
    isProtected: Boolean,
    actionEnabled: Boolean,
    onInstall: (() -> Unit)?,
    onRemove: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = name, fontWeight = FontWeight.SemiBold)
                Text(
                    text = version,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = TextMuted
                )
                detail?.takeIf { it.isNotBlank() }?.let {
                    Text(text = it, fontSize = 12.sp, color = TextMuted)
                }
                if (installed) {
                    Text(text = "Terpasang", fontSize = 12.sp, color = StatusRunning)
                }
            }
            when {
                isProtected -> Text(text = "Inti", color = TextMuted)
                installed -> OutlinedButton(onClick = onRemove, enabled = actionEnabled) {
                    Text("Hapus")
                }
                onInstall != null -> Button(onClick = onInstall, enabled = actionEnabled) {
                    Text("Pasang")
                }
            }
        }
    }
}

@Composable
private fun ConfirmDialog(
    pending: PendingAction,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    val names = pending.names.joinToString()
    val title = when (pending.action) {
        ApkAction.INSTALL -> "Pasang $names"
        ApkAction.REMOVE -> "Hapus $names"
        ApkAction.UPGRADE -> "Tingkatkan semua paket"
    }
    val confirmLabel = when (pending.action) {
        ApkAction.INSTALL -> "Pasang"
        ApkAction.REMOVE -> "Hapus"
        ApkAction.UPGRADE -> "Tingkatkan"
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = { PendingBody(pending) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = pending.plan != null && pending.error == null
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onCancel) {
                Text("Batal")
            }
        }
    )
}

/** Isi dialog: hasil pratinjau apk. Dependensi tambahan ditampilkan terpisah dari paket yang diminta. */
@Composable
private fun PendingBody(pending: PendingAction) {
    val error = pending.error
    val plan = pending.plan
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.verticalScroll(rememberScrollState())
    ) {
        when {
            error != null -> Text(text = error, color = StatusStopped)
            plan == null -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Text("Menghitung dependensi...")
            }
            else -> {
                val extra = plan.steps.count { step -> pending.names.none { it == step.name } }
                val summary = when {
                    plan.steps.isEmpty() ->
                        "Tidak ada perubahan yang terbaca dari pratinjau. Periksa output di bawah sebelum melanjutkan."
                    extra > 0 ->
                        "${plan.steps.size} paket akan diproses, termasuk $extra dependensi tambahan."
                    else -> "${plan.steps.size} paket akan diproses."
                }
                Text(text = summary)
                plan.steps.forEach { step ->
                    Text(
                        text = "${step.verb} ${step.name}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = TextPrimary
                    )
                }
                Text(text = "Output apk:", color = TextMuted, fontSize = 12.sp)
                Text(
                    text = plan.rawTail.ifEmpty { "(kosong)" },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = TextMuted
                )
            }
        }
    }
}

@Composable
private fun LogDialog(name: String, text: String, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(name, fontFamily = FontFamily.Monospace, fontSize = 14.sp) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = text,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = TextPrimary
                )
            }
        },
        confirmButton = {
            OutlinedButton(onClick = onClose) {
                Text("Tutup")
            }
        }
    )
}
