package com.yhoh.goodnight.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yhoh.goodnight.data.NightSummary
import com.yhoh.goodnight.data.Settings
import com.yhoh.goodnight.data.SleepSession
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val dateFormat = DateTimeFormatter.ofPattern("M월 d일 (E) HH:mm").withZone(ZoneId.systemDefault())

@Composable
fun HomeScreen(vm: SleepViewModel, onStart: () -> Unit, onOpenSession: (Long) -> Unit) {
    val context = LocalContext.current
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val delay by vm.delayMinutes.collectAsStateWithLifecycle()
    val threshold by vm.thresholdDb.collectAsStateWithLifecycle()

    val permissions = buildList {
        add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[Manifest.permission.RECORD_AUDIO] == true) onStart()
        else Toast.makeText(context, "마이크 권한이 있어야 녹음할 수 있어요", Toast.LENGTH_LONG).show()
    }
    val startWithPermission = {
        val granted = permissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (granted) onStart() else launcher.launch(permissions)
    }

    LazyColumn(
        modifier = Modifier.padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Spacer(Modifier.height(24.dp))
            Text("꿀잠 도우미", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "폰을 충전기에 꽂아 머리맡에 두고 시작하세요.",
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
            )
        }
        item { sessions.firstOrNull()?.let { LastNightCard(it) { onOpenSession(it.id) } } }
        item {
            Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(180.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable { startWithPermission() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "잠자기 시작",
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        item {
            Text("잠들기 전 대기 시간", fontWeight = FontWeight.SemiBold)
            DelayStepper(delay, onChange = { vm.setDelay(it) })
            Text("감지 민감도", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Settings.THRESHOLD_CHOICES.forEach { (db, label) ->
                    FilterChip(
                        selected = threshold == db,
                        onClick = { vm.setThreshold(db) },
                        label = { Text(label) },
                    )
                }
            }
        }
        if (sessions.isNotEmpty()) {
            item { Text("지난 기록", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
        }
        items(sessions, key = { it.id }) { s -> SessionRow(s) { onOpenSession(s.id) } }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun LastNightCard(session: SleepSession, onClick: () -> Unit) {
    val end = session.endTime ?: return
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Text("지난밤", color = MaterialTheme.colorScheme.primary)
            Text(
                NightSummary.formatDuration(end - session.startTime),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "소리 이벤트 ${session.eventCount}번 · 녹음 시간의 " +
                    "${NightSummary.eventPercent(session.eventSeconds, session.startTime, end)}%",
            )
        }
    }
}

@Composable
private fun SessionRow(session: SleepSession, onClick: () -> Unit) {
    val end = session.endTime ?: return
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(dateFormat.format(Instant.ofEpochMilli(session.startTime)), fontWeight = FontWeight.SemiBold)
                Text(NightSummary.formatDuration(end - session.startTime))
            }
            Text("이벤트 ${session.eventCount}")
        }
    }
}

/** 대기 시간을 1분·5분 단위로 조절한다. 가운데 숫자를 누르면 직접 입력 */
@Composable
private fun DelayStepper(minutes: Int, onChange: (Int) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(onClick = { onChange(minutes - 5) }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("-5") }
        OutlinedButton(onClick = { onChange(minutes - 1) }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("-1") }
        Text(
            if (minutes == 0) "없음" else "${minutes}분",
            modifier = Modifier
                .widthIn(min = 64.dp)
                .clickable { editing = true }
                .padding(horizontal = 8.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        OutlinedButton(onClick = { onChange(minutes + 1) }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("+1") }
        OutlinedButton(onClick = { onChange(minutes + 5) }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("+5") }
    }
    if (editing) {
        var text by remember { mutableStateOf(minutes.toString()) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("잠들기 전 대기 시간 (분)") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { it.isDigit() }.take(3) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text("0 ~ ${Settings.MAX_DELAY_MINUTES}분") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    text.toIntOrNull()?.let(onChange)
                    editing = false
                }) { Text("확인") }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("취소") } },
        )
    }
}
