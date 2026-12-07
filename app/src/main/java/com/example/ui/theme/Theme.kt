package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val MayaDarkColorScheme = darkColorScheme(
    primary = CyberCyan,
    onPrimary = CyberVoid,
    primaryContainer = Color(0xFF0A2438),
    onPrimaryContainer = CyberCyan,
    secondary = CyberBlue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF102044),
    onSecondaryContainer = CyberTextPrimary,
    tertiary = CyberEmerald,
    onTertiary = CyberVoid,
    background = CyberVoid,
    onBackground = CyberTextPrimary,
    surface = CyberSurface,
    onSurface = CyberTextPrimary,
    surfaceVariant = CyberSurfaceElevated,
    onSurfaceVariant = CyberTextSecondary,
    outline = CyberBorder,
    error = CyberDanger,
    onError = Color.White
)

@Composable
fun MayaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MayaDarkColorScheme,
        typography = Typography,
        content = content
    )
}
