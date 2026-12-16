package com.yhoh.malhaevoca.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yhoh.malhaevoca.learn.StudyStats
import com.yhoh.malhaevoca.speech.Speaker
import java.time.LocalDate

/** 오늘 탭: 현재 유닛과 코스 시작 버튼 */
@Composable
fun TodayScreen(
    vm: StudyViewModel,
    onStartCourse: (reviewOnly: Boolean) -> Unit,
    onResume: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val days by vm.studyDays.collectAsStateWithLifecycle()
    val ttsState by vm.speaker.state.collectAsStateWithLifecycle()
    val resumable by vm.resumable.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val now = System.currentTimeMillis()
    val dueCount = items.count { it.dueAt <= now }.coerceAtMost(settings.maxReview)
    val today = LocalDate.now()
    val todayRecord = days.firstOrNull { it.date == today.toString() }
    val doneToday = todayRecord?.unitsDone?.isNotBlank() == true
    val streak = StudyStats.streak(days.map { LocalDate.parse(it.date) }, today)
    val lesson = vm.curriculum.lesson(settings.currentUnit)
    // 마지막 유닛까지 마쳤는지
    val allDone = settings.currentUnit == vm.lastUnit &&
        days.any { d -> d.unitsDone.split(",").contains(vm.lastUnit.toString()) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("말해보카Me", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onOpenSettings) { Text("⚙ 설정") }
        }
        Text("🔥 ${streak}일 연속 · 오늘 ${(todayRecord?.seconds ?: 0) / 60}분", style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(20.dp))

        if (ttsState == Speaker.State.MISSING_VOICE || ttsState == Speaker.State.ERROR) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.padding(16.dp)) {
                    Text("영어 음성을 쓸 수 없어요", fontWeight = FontWeight.Bold)
                    Text("휴대폰 설정에서 'Google 음성 인식 및 합성'의 영어(미국) 음성 데이터를 설치해 주세요.")
                    TextButton(onClick = {
                        try {
                            context.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
                        } catch (e: ActivityNotFoundException) {
                        }
                    }) { Text("음성 데이터 설치하기") }
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        resumable?.let { snap ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        if (snap.unit != null) "유닛 ${snap.unit} 코스를 하던 중이에요" else "복습을 하던 중이에요",
                        fontWeight = FontWeight.Bold,
                    )
                    Text("${snap.history.size + (if (snap.pending != null) 1 else 0)}개 화면까지 했어요. 이어서 할 수 있어요.")
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = onResume, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("▶ 이어 하기") }
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    "레벨 ${vm.curriculum.level} ${vm.curriculum.title} · 유닛 ${settings.currentUnit} / ${vm.lastUnit}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (lesson != null) {
                    Text(lesson.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("문법: ${lesson.grammar.pattern}", style = MaterialTheme.typography.bodyMedium)
                    Text("새 단어 ${lesson.words.size}개 · 복습 ${dueCount}문제 · 약 20분", style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(16.dp))
                when {
                    allDone -> Text("준비된 유닛을 모두 마쳤어요! 다음 유닛은 곧 추가됩니다. 복습을 계속해 주세요.")
                    doneToday -> Text("✅ 오늘 코스를 마쳤어요.", fontWeight = FontWeight.Bold)
                }
                if (!allDone) {
                    Button(onClick = { onStartCourse(false) }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                        Text(
                            when {
                                resumable != null -> "처음부터 새로 시작"
                                doneToday -> "다음 유닛 미리 하기"
                                else -> "오늘의 코스 시작"
                            },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { onStartCourse(true) },
                    enabled = dueCount > 0,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (dueCount > 0) "복습만 하기 (${dueCount}문제)" else "지금 복습할 문제가 없어요") }
            }
        }

        Spacer(Modifier.height(20.dp))
        Text(
            "하루 코스는 복습 → 새 단어 → 문법 → 듣기 → 말하기 순서로 진행돼요. " +
                "틀린 문제는 코스 끝에 한 번 더 나오고, 잊을 때쯤 다시 복습으로 나와요.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}
