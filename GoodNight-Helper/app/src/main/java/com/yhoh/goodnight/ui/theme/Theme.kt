package com.yhoh.goodnight.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// 밤에 눈부시지 않도록 항상 어두운 남색 테마를 쓴다.
val Night = Color(0xFF0B1026)
val NightSurface = Color(0xFF161D3A)
val Moon = Color(0xFFB8C4FF)
val Quiet = Color(0xFF5A6280)
val SnoreLight = Color(0xFFFFD54F)
val SnoreLoud = Color(0xFFFF8A3D)
val SnoreEpic = Color(0xFFFF4D4D)
val Talk = Color(0xFF4FC3F7)
val Blocked = Color(0xFFE53935)

private val colors = darkColorScheme(
    primary = Moon,
    onPrimary = Night,
    background = Night,
    surface = NightSurface,
    surfaceVariant = NightSurface,
    onBackground = Color(0xFFE6E9F5),
    onSurface = Color(0xFFE6E9F5),
)

@Composable
fun GoodNightTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
