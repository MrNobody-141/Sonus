package com.sonus.app.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/**
 * Project Sonus theme (ARCHITECTURE.md §10):
 *  - Dynamic colour on Android 12+ (Material You wallpaper colours) — the OS-native look.
 *  - Fallback palette is an authored deep-teal + warm paper scheme, deliberately
 *    flat: no gradients, no glass, no purple/blue "AI" defaults.
 *  - Expressive touches come from shape/motion (drawer, FAB-style actions), per
 *    the material-3-expressive skill, not from decoration.
 */
private val SonusLight = lightColorScheme(
    primary = Color(0xFF0F5E5C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFBFEFEA),
    onPrimaryContainer = Color(0xFF003735),
    secondary = Color(0xFF4A635F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCDE8E1),
    onSecondaryContainer = Color(0xFF06201C),
    tertiary = Color(0xFF8A6D2F),
    onTertiary = Color.White,
    background = Color(0xFFF7F5EF),
    onBackground = Color(0xFF1A1C1B),
    surface = Color(0xFFF7F5EF),
    onSurface = Color(0xFF1A1C1B),
    surfaceVariant = Color(0xFFE2E3DC),
    onSurfaceVariant = Color(0xFF424844),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
)

private val SonusDark = darkColorScheme(
    primary = Color(0xFF7ED3CB),
    onPrimary = Color(0xFF003735),
    primaryContainer = Color(0xFF00504D),
    onPrimaryContainer = Color(0xFFBFEFEA),
    secondary = Color(0xFFB1CCC5),
    onSecondary = Color(0xFF1C3530),
    secondaryContainer = Color(0xFF354B46),
    onSecondaryContainer = Color(0xFFCDE8E1),
    background = Color(0xFF121413),
    onBackground = Color(0xFFE2E3DC),
    surface = Color(0xFF121413),
    onSurface = Color(0xFFE2E3DC),
    surfaceVariant = Color(0xFF424844),
    onSurfaceVariant = Color(0xFFC2C8C2),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

@Composable
fun SonusTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> SonusDark
        else -> SonusLight
    }
    MaterialTheme(colorScheme = colors, content = content)
}
