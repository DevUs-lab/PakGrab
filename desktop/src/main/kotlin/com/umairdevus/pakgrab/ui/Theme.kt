package com.umairdevus.pakgrab.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.umairdevus.pakgrab.model.ThemeMode

private val Green = Color(0xFF1A7A4A)
private val GreenLight = Color(0xFF2FA36B)
private val GreenDark = Color(0xFF145C38)
private val DarkBackground = Color(0xFF101512)
private val DarkSurface = Color(0xFF18201C)
private val LightBackground = Color(0xFFF6F8F6)

private val LightColors = lightColorScheme(
    primary = Green,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD7F2E3),
    onPrimaryContainer = Color(0xFF0A3D25),
    secondary = Color(0xFF4A6353),
    background = LightBackground,
    onBackground = Color(0xFF18201C),
    surface = Color.White,
    onSurface = Color(0xFF18201C),
    surfaceVariant = Color(0xFFE8EFEA),
    onSurfaceVariant = Color(0xFF3E4C43),
    error = Color(0xFFB3261E),
)

private val DarkColors = darkColorScheme(
    primary = GreenLight,
    onPrimary = Color(0xFF042213),
    primaryContainer = GreenDark,
    onPrimaryContainer = Color(0xFFD7F2E3),
    secondary = Color(0xFF9DC2AB),
    background = DarkBackground,
    onBackground = Color(0xFFE2EAE4),
    surface = DarkSurface,
    onSurface = Color(0xFFE2EAE4),
    surfaceVariant = Color(0xFF24312A),
    onSurfaceVariant = Color(0xFFB9C9BF),
    error = Color(0xFFFFB4AB),
)

@Composable
fun shouldUseDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun PakGrabTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography(),
        content = content,
    )
}
