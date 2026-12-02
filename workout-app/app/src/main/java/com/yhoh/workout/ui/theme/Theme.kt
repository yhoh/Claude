package com.yhoh.workout.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Green = Color(0xFF2E7D32)
private val LightGreen = Color(0xFF81C784)

// 앱 전체 색상 테마. 휴대폰이 다크 모드면 어두운 색을 쓴다.
@Composable
fun WorkoutTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) {
        darkColorScheme(primary = LightGreen)
    } else {
        lightColorScheme(primary = Green)
    }
    MaterialTheme(colorScheme = colors, content = content)
}
