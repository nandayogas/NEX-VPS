package com.nexvps.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexvps.app.monitor.GuestProcess
import com.nexvps.app.monitor.MonitorUiState
import com.nexvps.app.monitor.MonitorViewModel
import com.nexvps.app.services.ServiceCardState
import com.nexvps.app.services.ServiceUiState
import com.nexvps.app.services.ServiceViewModel
import com.nexvps.app.ui.theme.Accent
import com.nexvps.app.ui.theme.StatusRunning
import com.nexvps.app.ui.theme.StatusStopped
import com.nexvps.app.ui.theme.TextMuted
import kotlinx.coroutines.delay

private const val KB = 1024.0
private const val MB = KB * 1024
private const val GB = MB * 1024

@Composable
fun HomeScreen(viewModel: MonitorViewModel = viewModel()) {
    val serviceVm: ServiceViewModel = viewModel()
    val state by viewModel.state.collectAsState()
    val services by serviceVm.state.collectAsState()
    var confirmStop by rememberSaveable { mutableStateOf(false) }

    // Polling hanya berjalan selama layar Home tampil.
    LaunchedEffect(Unit) {
        while (true) {
            viewModel.refresh()
            serviceVm.refresh()
            delay(2_000)
        }
    }

    val otherCount = state.processes.count { !it.isSelf }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = "NEX VPS",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
        }
        item { StatusCard(state) }
        item {
            ServicesCard(
                state = services,
                onStart = serviceVm::start,
                onStop = serviceVm::stop,
                onRestart = serviceVm::restart,
                onSavePort = serviceVm::savePort,
                onSaveLimit = serviceVm::saveLimit,
                onLog = serviceVm::showLog
            )
        }
        item { MetricsCard(state) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Proses (${state.processes.size})",
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.weight(1f))
                if (otherCount > 0) {
                    OutlinedButton(onClick = { confirmStop = true }) {
                        Text("Hentikan semua")
                    }
                }
            }
        }
        item {
            state.message?.let { Text(text = it, color = TextMuted) }
        }
        if (state.processes.isEmpty()) {
            item {
                Text(
                    text = "Tidak ada proses NEX VPS yang berjalan.",
                    color = TextMuted
                )
            }
        }
        items(state.processes, key = { it.pid }) { proc ->
            ProcessRow(proc, onStop = { viewModel.terminate(proc.pid) })
        }
    }

    services.logTitle?.let { title ->
        AlertDialog(
            onDismissRequest = serviceVm::closeLog,
            title = { Text(title) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = services.logText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = serviceVm::closeLog) {
                    Text("Tutup")
                }
            }
        )
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Hentikan semua proses?") },
            text = {
                Text(
                    "Semua proses di bawah NEX VPS akan dihentikan, termasuk sesi terminal yang sedang berjalan. " +
                        "Isi rootfs tidak ikut dihapus."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.terminateAllGuest()
                    confirmStop = false
                }) {
                    Text("Hentikan", color = StatusStopped)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmStop = false }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun ServicesCard(
    state: ServiceUiState,
    onStart: (String) -> Unit,
    onStop: (String) -> Unit,
    onRestart: (String) -> Unit,
    onSavePort: (String, String) -> Unit,
    onSaveLimit: (String, String) -> Unit,
    onLog: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = "Layanan", fontWeight = FontWeight.SemiBold)
            Text(
                text = "Berhenti saat aplikasi ditutup. Port di bawah 1024 tidak bisa dipakai.",
                color = TextMuted,
                style = MaterialTheme.typography.bodySmall
            )
            state.cards.forEach { card ->
                Spacer(modifier = Modifier.size(12.dp))
                ServiceRow(
                    card = card,
                    busy = state.busyId != null,
                    onStart = { onStart(card.spec.id) },
                    onStop = { onStop(card.spec.id) },
                    onRestart = { onRestart(card.spec.id) },
                    onSavePort = { text -> onSavePort(card.spec.id, text) },
                    onSaveLimit = { text -> onSaveLimit(card.spec.id, text) },
                    onLog = { onLog(card.spec.id) }
                )
            }
            state.message?.let {
                Spacer(modifier = Modifier.size(12.dp))
                Text(text = it, color = TextMuted)
            }
        }
    }
}

@Composable
private fun ServiceRow(
    card: ServiceCardState,
    busy: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRestart: () -> Unit,
    onSavePort: (String) -> Unit,
    onSaveLimit: (String) -> Unit,
    onLog: () -> Unit
) {
    var draft by rememberSaveable(card.port) { mutableStateOf(card.port.toString()) }
    val canControl = card.installed && !busy
    val statusText = when {
        !card.installed -> "Belum terpasang. Pasang ${card.spec.packageName} di tab Apps."
        card.running -> "Berjalan · PID ${card.pid ?: "-"} · port ${card.port}"
        else -> "Berhenti · port ${card.port}"
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = card.spec.title, fontWeight = FontWeight.SemiBold)
                Text(
                    text = statusText,
                    color = if (card.running) StatusRunning else TextMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.filter(Char::isDigit).take(5) },
                singleLine = true,
                label = { Text("Port") },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { onSavePort(draft) }),
                modifier = Modifier.width(120.dp)
            )
        }
        var limitDraft by rememberSaveable(card.limitMb) { mutableStateOf(card.limitMb.toString()) }
        OutlinedTextField(
            value = limitDraft,
            onValueChange = { limitDraft = it.filter(Char::isDigit).take(4) },
            singleLine = true,
            label = { Text("Batas RAM MB (0 = tanpa batas)") },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { onSaveLimit(limitDraft) }),
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (card.running) {
                OutlinedButton(
                    onClick = onStop,
                    enabled = canControl,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Stop", color = StatusStopped)
                }
                OutlinedButton(
                    onClick = onRestart,
                    enabled = canControl,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Restart")
                }
            } else {
                Button(
                    onClick = onStart,
                    enabled = canControl,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Start")
                }
            }
            OutlinedButton(onClick = onLog, modifier = Modifier.weight(1f)) {
                Text("Log")
            }
        }
    }
}

@Composable
private fun StatusCard(state: MonitorUiState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (state.guestRunning) StatusRunning else StatusStopped)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (state.guestRunning) "Berjalan" else "Berhenti",
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.size(8.dp))
            Text(
                text = if (state.guestRunning) {
                    "Uptime sandbox: ${formatDuration(state.guestUptimeSec)}"
                } else {
                    "Tidak ada proses PRoot yang aktif. Buka tab Terminal untuk memulai shell Linux."
                },
                color = TextMuted
            )
        }
    }
}

@Composable
private fun MetricsCard(state: MonitorUiState) {
    val s = state.system
    val total = s?.memTotalKb
    val avail = s?.memAvailableKb
    val usedKb = if (total != null && avail != null) total - avail else null

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = "Metrik nyata", fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.size(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricTile(
                    title = "CPU perangkat",
                    value = s?.cpuPercent?.let { "%.1f%%".format(it) } ?: "Tidak terbaca",
                    history = state.cpuHistory,
                    maxValue = 100.0,
                    color = Accent,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    title = "RAM perangkat",
                    value = if (usedKb != null && total != null) {
                        "${formatSize(usedKb * KB)} / ${formatSize(total * KB)}"
                    } else {
                        "Tidak terbaca"
                    },
                    history = state.ramHistory,
                    maxValue = 100.0,
                    color = StatusRunning,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.size(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricTile(
                    title = "CPU proses NEX VPS",
                    value = state.guestCpuPercent?.let { "%.1f%%".format(it) } ?: "Menunggu sampel",
                    history = emptyList(),
                    maxValue = 100.0,
                    color = Accent,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    title = "RAM proses NEX VPS",
                    value = formatSize(state.guestRssKb * KB),
                    history = emptyList(),
                    maxValue = 100.0,
                    color = Accent,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.size(8.dp))
            MetricLine(
                "Penyimpanan partisi",
                if (s?.storageTotalBytes != null && s.storageFreeBytes != null) {
                    "${formatSize((s.storageTotalBytes - s.storageFreeBytes).toDouble())} / " +
                        formatSize(s.storageTotalBytes.toDouble())
                } else {
                    "Tidak terbaca"
                }
            )
            MetricLine(
                "Jaringan aplikasi (kirim / terima)",
                "↑ ${formatSize(s?.txBytesPerSec)}/s   ↓ ${formatSize(s?.rxBytesPerSec)}/s"
            )
            MetricLine(
                "Total jaringan aplikasi",
                "↑ ${formatSize(s?.txTotalBytes?.toDouble())}   ↓ ${formatSize(s?.rxTotalBytes?.toDouble())}"
            )
            MetricLine("Uptime perangkat", formatDuration(s?.deviceUptimeSec))
        }
    }
}

@Composable
private fun MetricTile(
    title: String,
    value: String,
    history: List<Double>,
    maxValue: Double,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(12.dp)
    ) {
        Text(
            text = title,
            color = TextMuted,
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = value,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (history.size >= 2) {
            Spacer(modifier = Modifier.size(8.dp))
            Sparkline(
                values = history,
                maxValue = maxValue,
                color = color,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
            )
        }
    }
}

@Composable
private fun Sparkline(values: List<Double>, maxValue: Double, color: Color, modifier: Modifier) {
    Canvas(modifier = modifier) {
        if (values.size < 2) return@Canvas
        val path = Path()
        val step = size.width / (values.size - 1)
        values.forEachIndexed { i, v ->
            val x = i * step
            val fraction = (v / maxValue).coerceIn(0.0, 1.0).toFloat()
            val y = size.height - fraction * size.height
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path = path, color = color, style = Stroke(width = 2.dp.toPx()))
    }
}

/** Label di atas, nilai di bawah. Tidak saling berebut lebar. */
@Composable
private fun MetricLine(label: String, value: String) {
    Column(modifier = Modifier
        .fillMaxWidth()
        .padding(vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = TextMuted,
            style = MaterialTheme.typography.bodySmall
        )
        Text(text = value, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ProcessRow(proc: GuestProcess, onStop: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (proc.isSelf) "${proc.name} (aplikasi ini)" else proc.name,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = proc.command,
                    color = TextMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "PID ${proc.pid} · ${proc.state} · CPU ${proc.cpuPercent?.let { "%.1f%%".format(it) } ?: "-"} · " +
                        "RAM ${formatSize(proc.rssKb * KB)}",
                    color = TextMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (!proc.isSelf) {
                TextButton(onClick = onStop) {
                    Text("Hentikan", color = StatusStopped)
                }
            }
        }
    }
}

private fun formatSize(bytes: Double?): String = when {
    bytes == null -> "Tidak terbaca"
    bytes >= GB -> "%.2f GB".format(bytes / GB)
    bytes >= MB -> "%.1f MB".format(bytes / MB)
    bytes >= KB -> "%.0f KB".format(bytes / KB)
    else -> "%.0f B".format(bytes)
}

private fun formatDuration(sec: Double?): String {
    if (sec == null) return "Tidak terbaca"
    val s = sec.toLong().coerceAtLeast(0L)
    val days = s / 86_400
    val hours = (s % 86_400) / 3_600
    val minutes = (s % 3_600) / 60
    return when {
        days > 0 -> "$days hari $hours jam $minutes menit"
        hours > 0 -> "$hours jam $minutes menit"
        else -> "$minutes menit ${s % 60} detik"
    }
}
