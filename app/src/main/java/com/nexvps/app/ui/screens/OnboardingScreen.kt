package com.nexvps.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexvps.app.ui.theme.TextMuted

private val onboardingPages = listOf(
    "Linux di Android" to "NEX VPS menjalankan userspace Linux Alpine ARM64 di perangkat kamu tanpa root.",
    "Kendali penuh" to "Terminal Bash, file manager, package manager, dan layanan server akan ada di satu aplikasi.",
    "Data nyata" to "Semua metrik CPU, RAM, dan jaringan berasal dari pengukuran sistem, bukan data contoh."
)

@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    var pageIndex by remember { mutableIntStateOf(0) }
    val (title, body) = onboardingPages[pageIndex]
    val isLast = pageIndex == onboardingPages.lastIndex

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = body,
            color = TextMuted,
            style = MaterialTheme.typography.bodyLarge
        )
        Spacer(modifier = Modifier.height(32.dp))
        Text(
            text = "${pageIndex + 1} / ${onboardingPages.size}",
            color = TextMuted
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = {
                if (isLast) onFinish() else pageIndex++
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isLast) "Mulai" else "Lanjut")
        }
    }
}
