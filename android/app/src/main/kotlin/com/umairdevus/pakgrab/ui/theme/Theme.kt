package com.umairdevus.pakgrab.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.umairdevus.pakgrab.data.settings.Theme as AppTheme

// ---------------------------------------------------------------------------
// Brand palette — deep green primary (#1A7A4A), used whenever dynamic color
// (Material You, Android 12+) is unavailable.
// ---------------------------------------------------------------------------

private val BrandGreen = Color(0xFF1A7A4A)

private val LightColorScheme = lightColorScheme(
    primary = BrandGreen,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA5F2C4),
    onPrimaryContainer = Color(0xFF00391D),
    secondary = Color(0xFF4E6355),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD1E8D8),
    onSecondaryContainer = Color(0xFF0B1F14),
    tertiary = Color(0xFF3D6373),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC1E9FB),
    onTertiaryContainer = Color(0xFF001F2A),
    background = Color(0xFFF6FBF4),
    onBackground = Color(0xFF171D18),
    surface = Color(0xFFF6FBF4),
    onSurface = Color(0xFF171D18),
    surfaceVariant = Color(0xFFDDE5DD),
    onSurfaceVariant = Color(0xFF414942),
    outline = Color(0xFF717970),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF8AD8AE),
    onPrimary = Color(0xFF00391D),
    primaryContainer = Color(0xFF00522C),
    onPrimaryContainer = Color(0xFFA5F2C4),
    secondary = Color(0xFFB3CCBB),
    onSecondary = Color(0xFF1F3529),
    secondaryContainer = Color(0xFF354B3E),
    onSecondaryContainer = Color(0xFFD1E8D8),
    tertiary = Color(0xFFA5CEDF),
    onTertiary = Color(0xFF063542),
    tertiaryContainer = Color(0xFF234B59),
    onTertiaryContainer = Color(0xFFC1E9FB),
    background = Color(0xFF101510),
    onBackground = Color(0xFFE0E4DD),
    surface = Color(0xFF101510),
    onSurface = Color(0xFFE0E4DD),
    surfaceVariant = Color(0xFF414942),
    onSurfaceVariant = Color(0xFFC1CCC2),
    outline = Color(0xFF8C968C),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

// ---------------------------------------------------------------------------
// Shared corner radii — every screen clips to these shapes so list thumbnails,
// sheets and buttons share one radius scale (8 / 12 / 16 / 28 dp).
// ---------------------------------------------------------------------------

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val AppTypography = Typography()

/**
 * PakGrab Material 3 theme.
 *
 * - Android 12+ ([Build.VERSION_CODES.S]): Material You dynamic color derived
 *   from the user's wallpaper.
 * - Older versions: the brand palette above with deep green as primary.
 * - Dark / light follows the stored DataStore theme ([appTheme]); SYSTEM defers
 *   to the platform setting.
 */
@Composable
fun PakGrabTheme(
    appTheme: AppTheme = AppTheme.SYSTEM,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (appTheme) {
        AppTheme.DARK -> true
        AppTheme.LIGHT -> false
        AppTheme.SYSTEM -> systemDark
    }
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkColorScheme
        else -> LightColorScheme
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
