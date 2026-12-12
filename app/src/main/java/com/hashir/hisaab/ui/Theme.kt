package com.hashir.hisaab.ui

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

val ExpenseRed = Color(0xFFD84343)
val IncomeGreen = Color(0xFF1E9E63)

private val Light = lightColorScheme(
    primary = Color(0xFF1B6E5A),
    secondary = Color(0xFF4A635B),
    tertiary = Color(0xFF3F6375),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF86D7BE),
    secondary = Color(0xFFB1CCC2),
    tertiary = Color(0xFFA7CCE1),
)

@Composable
fun HisaabTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
