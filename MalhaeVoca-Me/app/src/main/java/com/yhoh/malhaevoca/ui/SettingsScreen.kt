package com.yhoh.malhaevoca.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.yhoh.malhaevoca.learn.ReminderTime
import java.time.LocalDate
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
    val notice by vm.notice.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // 안드로이드 13 이상에서는 알림을 켤 때 권한을 물어본다
    val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.setReminder(granted, settings.reminderHour, settings.reminderMinute)
    }
    fun enableReminder() {
        val needs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needs) notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        else vm.setReminder(true, settings.reminderHour, settings.reminderMinute)
    }

    // 백업 파일 저장·열기 (휴대폰의 파일 선택 화면)
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.exportBackup(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importBackup(uri)
    }
    var confirmImport by remember { mutableStateOf(false) }

    if (confirmImport) {
        AlertDialog(
            onDismissRequest = { confirmImport = false },
            title = { Text("백업 가져오기") },
            text = { Text("지금 휴대폰에 있는 학습 기록은 모두 지워지고 백업 파일의 기록으로 바뀌어요. 계속할까요?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmImport = false
                    importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                }) { Text("파일 고르기") }
            },
            dismissButton = { TextButton(onClick = { confirmImport = false }) { Text("취소") } },
        )
    }
    notice?.let {
        AlertDialog(
            onDismissRequest = { vm.clearNotice() },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { vm.clearNotice() }) { Text("확인") } },
        )
    }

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

        Text("매일 학습 알림", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "오늘 코스를 아직 안 했으면 알려 드려요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = settings.reminderEnabled,
                onCheckedChange = { on ->
                    if (on) enableReminder() else vm.setReminder(false, settings.reminderHour, settings.reminderMinute)
                },
            )
        }
        TextButton(onClick = {
            TimePickerDialog(
                context,
                { _, hour, minute -> vm.setReminder(settings.reminderEnabled, hour, minute) },
                settings.reminderHour,
                settings.reminderMinute,
                false,
            ).show()
        }) { Text("알림 시각: ${ReminderTime.format(settings.reminderHour, settings.reminderMinute)}") }
        Spacer(Modifier.height(20.dp))

        Text("학습 기록 백업", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "휴대폰을 바꾸거나 앱을 다시 설치할 때 쓰세요. 백업 파일을 구글 드라이브 같은 곳에 저장해 두면 안전해요.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
        )
        Row {
            OutlinedButton(onClick = { exportLauncher.launch("malhaevoca-backup-${LocalDate.now()}.json") }) { Text("내보내기") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { confirmImport = true }) { Text("가져오기") }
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
