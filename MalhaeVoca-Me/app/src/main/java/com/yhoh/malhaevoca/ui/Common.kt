package com.yhoh.malhaevoca.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** 영어 문장 옆에 붙는 듣기 버튼 */
@Composable
fun SpeakButton(vm: StudyViewModel, text: String, label: String = "듣기", modifier: Modifier = Modifier) {
    FilledTonalButton(onClick = { vm.speak(text) }, modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🔊")
            Spacer(Modifier.width(6.dp))
            Text(label)
        }
    }
}

/** 정답률을 "80%" 같은 글자로 */
fun percent(correct: Int, total: Int): String = if (total == 0) "-" else "${correct * 100 / total}%"
