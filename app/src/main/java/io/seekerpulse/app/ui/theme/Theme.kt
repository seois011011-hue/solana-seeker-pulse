package io.seekerpulse.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SeekerDarkColorScheme = darkColorScheme(
    primary = SolanaMint,
    onPrimary = Color(0xFF042F1E),
    secondary = SolanaPurple,
    onSecondary = Color.White,
    background = DeepSlate,
    onBackground = Color(0xFFF1F5F9),
    surface = CardSlate,
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF94A3B8),
    error = DangerRed,
)

@Composable
fun SeekerPulseTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = SeekerDarkColorScheme,
        typography = Typography,
        content = content,
    )
}
