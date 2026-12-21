package com.nexvps.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexvps.app.BuildConfig
import com.nexvps.app.runtime.RuntimeConfig
import com.nexvps.app.runtime.RuntimeViewModel
import com.nexvps.app.ui.theme.StatusStopped
import com.nexvps.app.ui.theme.SurfaceDark
import com.nexvps.app.ui.theme.TextMuted
import com.nexvps.app.ui.theme.TextPrimary

@Composable
fun RuntimeScreen(viewModel: RuntimeViewModel = viewModel()) {
    val listState = rememberLazyListState()

    LaunchedEffect(viewModel.logLines.size) {
        if (viewModel.logLines.isNotEmpty()) {
            listState.animateScrollToItem(viewModel.logLines.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Runtime Linux",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Versi ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            color = TextMuted
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = if (viewModel.installed) "Rootfs Alpine terpasang" else "Rootfs belum terpasang",
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Alpine ${RuntimeConfig.ALPINE_VERSION} ARM64 + PRoot",
                    color = TextMuted
                )
                viewModel.binaryIssue?.let {
                    Text(text = it, color = StatusStopped)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { viewModel.install() },
                enabled = !viewModel.installed && !viewModel.busy,
                modifier = Modifier.weight(1f)
            ) {
                Text("Install")
            }
            OutlinedButton(
                onClick = { viewModel.runTest() },
                enabled = viewModel.installed && !viewModel.busy,
                modifier = Modifier.weight(1f)
            ) {
                Text("Uji")
            }
            OutlinedButton(
                onClick = { viewModel.removeRootfs() },
                enabled = viewModel.installed && !viewModel.busy,
                modifier = Modifier.weight(1f)
            ) {
                Text("Hapus")
            }
        }

        if (viewModel.busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Text(text = "Log", fontWeight = FontWeight.SemiBold)
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(SurfaceDark, RoundedCornerShape(12.dp))
                .padding(12.dp)
        ) {
            items(viewModel.logLines) { line ->
                Text(
                    text = line,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = TextPrimary
                )
            }
        }
    }
}
