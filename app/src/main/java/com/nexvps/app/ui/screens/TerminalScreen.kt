package com.nexvps.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexvps.app.runtime.TerminalViewModel
import com.nexvps.app.ui.theme.StatusStopped
import com.nexvps.app.ui.theme.TextMuted
import com.nexvps.app.ui.theme.TextPrimary

@Composable
fun TerminalScreen(viewModel: TerminalViewModel = viewModel()) {
    var input by remember { mutableStateOf("") }
    val session = viewModel.active
    val listState = rememberLazyListState()

    val monoStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = TextPrimary)
    val textMeasurer = rememberTextMeasurer()
    val cell = remember(monoStyle) { textMeasurer.measure("M", monoStyle).size }

    val keys: List<Pair<String, () -> Unit>> = listOf(
        "Esc" to { viewModel.sendRaw("\u001b") },
        "Tab" to { viewModel.sendRaw("\t") },
        (if (viewModel.ctrlArmed) "Ctrl*" else "Ctrl") to { viewModel.toggleCtrl() },
        (if (viewModel.altArmed) "Alt*" else "Alt") to { viewModel.toggleAlt() },
        "↑" to { viewModel.sendRaw("\u001b[A") },
        "↓" to { viewModel.sendRaw("\u001b[B") },
        "←" to { viewModel.sendRaw("\u001b[D") },
        "→" to { viewModel.sendRaw("\u001b[C") },
        "^C" to { viewModel.sendRaw("\u0003") },
        "^D" to { viewModel.sendRaw("\u0004") },
        "^Z" to { viewModel.sendRaw("\u001a") },
        "^L" to { viewModel.sendRaw("\u000c") },
        "|" to { viewModel.sendRaw("|") },
        "~" to { viewModel.sendRaw("~") },
        "/" to { viewModel.sendRaw("/") },
        "-" to { viewModel.sendRaw("-") }
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Terminal",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(onClick = { viewModel.openSession() }) {
                Text("+ Tab")
            }
            if (session != null) {
                OutlinedButton(onClick = { viewModel.closeSession(session.id) }) {
                    Text("Tutup")
                }
            }
        }

        if (viewModel.sessions.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(viewModel.sessions, key = { it.id }) { s ->
                    FilterChip(
                        selected = s.id == viewModel.activeId,
                        onClick = { viewModel.selectSession(s.id) },
                        label = { Text(if (s.running) s.title else "${s.title} (selesai)") }
                    )
                }
            }
        }

        viewModel.message?.let {
            Text(text = it, color = StatusStopped, fontSize = 12.sp)
        }

        if (!viewModel.bashReady) {
            Button(
                onClick = { viewModel.setupBash() },
                enabled = !viewModel.busy
            ) {
                Text("Pasang bash")
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color(0xFF05070A), RoundedCornerShape(12.dp))
                .padding(8.dp)
        ) {
            val density = LocalDensity.current
            val cols = (with(density) { maxWidth.toPx() } / cell.width).toInt().coerceAtLeast(20)
            val rows = (with(density) { maxHeight.toPx() } / cell.height).toInt().coerceAtLeast(5)
            LaunchedEffect(cols, rows) {
                viewModel.resize(cols, rows)
            }

            if (session == null) {
                Text(
                    text = "Tekan + Tab untuk membuka shell.",
                    color = TextMuted,
                    style = monoStyle
                )
            } else {
                val lines = session.buffer.lines
                val current = session.buffer.current
                LaunchedEffect(lines.size, current) {
                    listState.scrollToItem(lines.size)
                }
                LazyColumn(state = listState) {
                    items(lines.size + 1) { index ->
                        Text(
                            text = if (index < lines.size) lines[index] else current,
                            style = monoStyle
                        )
                    }
                }
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(keys) { (label, action) ->
                OutlinedButton(
                    onClick = action,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(label, fontSize = 13.sp)
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { v ->
                    if ((viewModel.ctrlArmed || viewModel.altArmed) && v.length > input.length) {
                        viewModel.sendKey(v.last())
                    } else {
                        input = v
                    }
                },
                modifier = Modifier.weight(1f),
                singleLine = true,
                textStyle = monoStyle,
                placeholder = { Text("Perintah...", color = TextMuted) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    viewModel.sendLine(input)
                    input = ""
                })
            )
            Button(
                onClick = {
                    viewModel.sendLine(input)
                    input = ""
                },
                enabled = session != null && session.running
            ) {
                Text("Kirim")
            }
        }
    }
}
