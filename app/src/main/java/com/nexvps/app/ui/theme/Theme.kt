package com.nexvps.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Charcoal = Color(0xFF0B0D12)
val SurfaceDark = Color(0xFF151922)
val SurfaceVariantDark = Color(0xFF1E2430)
val Accent = Color(0xFF2F6BFF)
val StatusRunning = Color(0xFF22C55E)
val StatusStopped = Color(0xFFEF4444)
val TextPrimary = Color(0xFFE6E9EF)
val TextMuted = Color(0xFF8A93A6)

private val NexColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    background = Charcoal,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = TextMuted
)

@Composable
fun NexVpsTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = NexColors, content = content)
}
