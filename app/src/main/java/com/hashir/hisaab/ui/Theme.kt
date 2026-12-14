package com.hashir.hisaab.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Money colours, kept apart from the burgundy so spending never looks like a button.
val ExpenseRed = Color(0xFFD9534F)
val IncomeGreen = Color(0xFF2E8B67)

/*
 * "Burgundy and brass": a deep wine burgundy, an old-gold brass accent and a muted teal, on warm
 * cream in light mode and a near-black with a hint of wine in dark mode. Burgundy pairs classically
 * with gold and cream, and teal is its complementary colour, used sparingly. The app always uses
 * these, not colours taken from the wallpaper.
 */
private val Light = lightColorScheme(
    primary = Color(0xFF7A1F3D),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFD9E1),
    onPrimaryContainer = Color(0xFF3E0019),
    inversePrimary = Color(0xFFFFB1C4),
    secondary = Color(0xFF8A6A1F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF6E3B4),
    onSecondaryContainer = Color(0xFF2B2000),
    tertiary = Color(0xFF2E6F6B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFBDEBE6),
    onTertiaryContainer = Color(0xFF00201E),
    background = Color(0xFFFCF8F5),
    onBackground = Color(0xFF221A1C),
    surface = Color(0xFFFCF8F5),
    onSurface = Color(0xFF221A1C),
    surfaceVariant = Color(0xFFF2DDE1),
    onSurfaceVariant = Color(0xFF514347),
    surfaceTint = Color(0xFF7A1F3D),
    outline = Color(0xFF847377),
    outlineVariant = Color(0xFFD6C2C6),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8F1EF),
    surfaceContainer = Color(0xFFF3EBE9),
    surfaceContainerHigh = Color(0xFFEDE5E3),
    surfaceContainerHighest = Color(0xFFE7DFDD),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFFB1C4),
    onPrimary = Color(0xFF5E1130),
    primaryContainer = Color(0xFF7A1F3D),
    onPrimaryContainer = Color(0xFFFFD9E1),
    inversePrimary = Color(0xFF7A1F3D),
    secondary = Color(0xFFE3C27A),
    onSecondary = Color(0xFF3F2E00),
    secondaryContainer = Color(0xFF5C4810),
    onSecondaryContainer = Color(0xFFF6E3B4),
    tertiary = Color(0xFF9FD3CD),
    onTertiary = Color(0xFF003734),
    tertiaryContainer = Color(0xFF1E504D),
    onTertiaryContainer = Color(0xFFBDEBE6),
    background = Color(0xFF191113),
    onBackground = Color(0xFFEFDFE1),
    surface = Color(0xFF191113),
    onSurface = Color(0xFFEFDFE1),
    surfaceVariant = Color(0xFF514347),
    onSurfaceVariant = Color(0xFFD6C2C6),
    surfaceTint = Color(0xFFFFB1C4),
    outline = Color(0xFF9F8C90),
    outlineVariant = Color(0xFF514347),
    surfaceContainerLowest = Color(0xFF140C0E),
    surfaceContainerLow = Color(0xFF22191B),
    surfaceContainer = Color(0xFF261D1F),
    surfaceContainerHigh = Color(0xFF312729),
    surfaceContainerHighest = Color(0xFF3C3234),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

@Composable
fun HisaabTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
