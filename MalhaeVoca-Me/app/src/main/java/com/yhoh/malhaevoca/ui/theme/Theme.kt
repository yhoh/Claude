package com.yhoh.malhaevoca.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Correct = Color(0xFF2E9E5B)
val Wrong = Color(0xFFE5484D)
/** 맞힌 빈칸 단어 강조색 */
val Highlight = Color(0xFFFF8F00)

private val light = lightColorScheme(
    primary = Color(0xFF3D5AFE),
    onPrimary = Color.White,
    secondary = Color(0xFF00A67E),
    background = Color(0xFFF7F8FC),
    surface = Color.White,
    surfaceVariant = Color(0xFFEDEFF7),
)

private val dark = darkColorScheme(
    primary = Color(0xFF8C9EFF),
    onPrimary = Color(0xFF101433),
    secondary = Color(0xFF4CD6A9),
    background = Color(0xFF111320),
    surface = Color(0xFF1B1E2E),
    surfaceVariant = Color(0xFF262A3D),
)

@Composable
fun MalhaeVocaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light, content = content)
}
