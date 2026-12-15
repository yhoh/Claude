package com.yhoh.malhaevoca.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yhoh.malhaevoca.data.Settings

@Composable
fun SettingsScreen(vm: StudyViewModel, onBack: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← 뒤로") }
            Text("설정", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))

        Text("영어 음성 속도", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row {
            Settings.SPEECH_RATE_CHOICES.forEach { (rate, label) ->
                FilterChip(
                    selected = settings.speechRate == rate,
                    onClick = { vm.setSpeechRate(rate) },
                    label = { Text(label) },
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
        }
        SpeakButton(vm, "Nice to meet you.", "들어 보기")
        Spacer(Modifier.height(20.dp))

        Text("하루 복습 문제 수 (최대)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row {
            Settings.MAX_REVIEW_CHOICES.forEach { n ->
                FilterChip(
                    selected = settings.maxReview == n,
                    onClick = { vm.setMaxReview(n) },
                    label = { Text("${n}문제") },
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
        }
        Spacer(Modifier.height(20.dp))

        Text("지금 배울 유닛", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "이미 아는 내용이면 건너뛸 수 있어요. 앞 유닛으로 돌아가 다시 배워도 기록은 그대로 남아요.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
        )
        vm.curriculum.lessons.forEach { lesson ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { vm.setCurrentUnit(lesson.unit) },
            ) {
                RadioButton(selected = settings.currentUnit == lesson.unit, onClick = { vm.setCurrentUnit(lesson.unit) })
                Column {
                    Text("유닛 ${lesson.unit}. ${lesson.title}")
                    Text(lesson.grammar.pattern, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}
