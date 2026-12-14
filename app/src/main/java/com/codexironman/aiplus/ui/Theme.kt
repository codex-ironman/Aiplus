package com.codexironman.aiplus.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Neutral, ChatGPT-like colours: plain white / charcoal, black & white buttons, no tints. */
private val Light = lightColorScheme(
    primary = Color(0xFF0D0D0D), onPrimary = Color.White,
    primaryContainer = Color(0xFFF2F2F2), onPrimaryContainer = Color(0xFF0D0D0D),
    secondary = Color(0xFF5D5D5D), onSecondary = Color.White,
    secondaryContainer = Color(0xFFECECEC), onSecondaryContainer = Color(0xFF0D0D0D),
    tertiary = Color(0xFF10A37F), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE3F5EF), onTertiaryContainer = Color(0xFF0B5E49),
    background = Color.White, onBackground = Color(0xFF0D0D0D),
    surface = Color.White, onSurface = Color(0xFF0D0D0D),
    surfaceVariant = Color(0xFFF4F4F4), onSurfaceVariant = Color(0xFF5D5D5D),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF9F9F9),
    surfaceContainer = Color(0xFFF7F7F7), surfaceContainerHigh = Color(0xFFF4F4F4),
    surfaceContainerHighest = Color(0xFFEDEDED),
    outline = Color(0xFFCFCFCF), outlineVariant = Color(0xFFE5E5E5),
    error = Color(0xFFD93025), onError = Color.White,
    errorContainer = Color(0xFFFDECEA), onErrorContainer = Color(0xFF8C1D18),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFECECEC), onPrimary = Color(0xFF0D0D0D),
    primaryContainer = Color(0xFF2F2F2F), onPrimaryContainer = Color(0xFFECECEC),
    secondary = Color(0xFFB4B4B4), onSecondary = Color(0xFF0D0D0D),
    secondaryContainer = Color(0xFF2F2F2F), onSecondaryContainer = Color(0xFFECECEC),
    tertiary = Color(0xFF19C37D), onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF15372C), onTertiaryContainer = Color(0xFFB8F0D8),
    background = Color(0xFF212121), onBackground = Color(0xFFECECEC),
    surface = Color(0xFF212121), onSurface = Color(0xFFECECEC),
    surfaceVariant = Color(0xFF303030), onSurfaceVariant = Color(0xFFB4B4B4),
    surfaceContainerLowest = Color(0xFF121212), surfaceContainerLow = Color(0xFF181818),
    surfaceContainer = Color(0xFF1E1E1E), surfaceContainerHigh = Color(0xFF2A2A2A),
    surfaceContainerHighest = Color(0xFF333333),
    outline = Color(0xFF4A4A4A), outlineVariant = Color(0xFF3A3A3A),
    error = Color(0xFFFF8A80), onError = Color.Black,
    errorContainer = Color(0xFF3B1D1B), onErrorContainer = Color(0xFFFFDAD6),
)

@Composable
fun isDark(mode: String): Boolean = when (mode) {
    "dark" -> true
    "light" -> false
    else -> isSystemInDarkTheme()
}

@Composable
fun AiPlusTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}
