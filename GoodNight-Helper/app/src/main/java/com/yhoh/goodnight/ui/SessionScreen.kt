package com.yhoh.goodnight.ui

import android.media.MediaPlayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yhoh.goodnight.data.NightSummary
import com.yhoh.goodnight.data.SoundEvent
import com.yhoh.goodnight.ui.theme.Blocked
import com.yhoh.goodnight.ui.theme.Quiet
import com.yhoh.goodnight.ui.theme.SnoreLoud
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())
private val headerFormat = DateTimeFormatter.ofPattern("M월 d일 (E) HH:mm").withZone(ZoneId.systemDefault())
private val hourFormat = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())

/** 하룻밤 결과 화면: 요약, 소리 크기 그래프, 소리 클립 목록 */
@Composable
fun SessionScreen(vm: SleepViewModel, sessionId: Long, onBack: () -> Unit, onDeleted: () -> Unit) {
    val session by remember(sessionId) { vm.session(sessionId) }.collectAsState(initial = null)
    val events by remember(sessionId) { vm.events(sessionId) }.collectAsState(initial = emptyList())
    var bins by remember { mutableStateOf<List<NightSummary.MinuteBin>>(emptyList()) }
    var blockedSeconds by remember { mutableStateOf(0L) }
    var playingId by remember { mutableStateOf<Long?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val player = remember { mutableStateOf<MediaPlayer?>(null) }

    val s = session
    LaunchedEffect(s?.endTime, events.size) {
        if (s != null) {
            val (b, blocked) = vm.chartData(s, events)
            bins = b
            blockedSeconds = blocked
        }
    }
    DisposableEffect(Unit) {
        onDispose { player.value?.release() }
    }

    fun play(event: SoundEvent) {
        player.value?.release()
        player.value = null
        if (playingId == event.id) {
            playingId = null
            return
        }
        val path = event.clipPath ?: return
        if (!File(path).exists()) return
        player.value = MediaPlayer().apply {
            setDataSource(path)
            setOnCompletionListener { playingId = null }
            prepare()
            start()
        }
        playingId = event.id
    }

    if (s == null) return
    val end = s.endTime ?: System.currentTimeMillis()

    LazyColumn(
        Modifier.padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("← 홈") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { confirmDelete = true }) { Text("삭제") }
            }
            Text(headerFormat.format(Instant.ofEpochMilli(s.startTime)), style = MaterialTheme.typography.titleLarge)
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Stat("기록 시간", NightSummary.formatDuration(end - s.startTime), Modifier.weight(1f))
                    Stat("소리 이벤트", "${s.eventCount}번", Modifier.weight(1f))
                    Stat("소리 비율", "${NightSummary.eventPercent(s.eventSeconds, s.startTime, end)}%", Modifier.weight(1f))
                }
            }
        }
        if (blockedSeconds >= 60) {
            item {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Blocked.copy(alpha = 0.25f)),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "마이크가 ${NightSummary.formatDuration(blockedSeconds * 1000)} 동안 막혀 있었어요",
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "그동안은 소리가 전혀 들어오지 않았어요. 다른 앱이 마이크를 쓰면 안드로이드가 이 앱에 " +
                                "빈 소리를 줘요. 갤럭시 워치를 차고 잔다면 삼성 헬스의 \"코골이 감지\"를 꺼 주세요.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("밤 동안 소리 크기", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    LoudnessChart(bins, totalMinutes = ((end - s.startTime) / 60_000).toInt() + 1)
                    Row(Modifier.fillMaxWidth()) {
                        Text(hourFormat.format(Instant.ofEpochMilli(s.startTime)), style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.weight(1f))
                        Text(hourFormat.format(Instant.ofEpochMilli(end)), style = MaterialTheme.typography.labelSmall)
                    }
                    Text(
                        "주황색: 큰 소리가 있었던 시간 (3단계에서 코골이·잠꼬대로 구분해요)\n빨간색: 마이크가 막혀 소리가 안 들어온 시간",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
        item { Text("소리 클립", style = MaterialTheme.typography.titleMedium) }
        if (events.isEmpty()) {
            item { Text("저장된 소리가 없어요. 조용한 밤이었네요.") }
        }
        items(events, key = { it.id }) { e ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { play(e) }) { Text(if (playingId == e.id) "■" else "▶") }
                    Column(Modifier.weight(1f)) {
                        Text(timeFormat.format(Instant.ofEpochMilli(e.startTime)), fontWeight = FontWeight.SemiBold)
                        Text("${e.durationSeconds}초 · 최대 ${e.peakDb.toInt()} dB", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { vm.toggleStar(e) }) { Text(if (e.starred) "★" else "☆") }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("이 기록을 삭제할까요?") },
            text = { Text("녹음 클립도 함께 지워져요.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteSession(sessionId)
                    onDeleted()
                }) { Text("삭제") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("취소") } },
        )
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

/** 1분마다 막대 하나. 높이는 그 분의 최대 소리 크기, 이벤트가 있던 분은 주황색 */
@Composable
private fun LoudnessChart(bins: List<NightSummary.MinuteBin>, totalMinutes: Int) {
    Canvas(Modifier.fillMaxWidth().height(140.dp)) {
        if (totalMinutes <= 0) return@Canvas
        val barWidth = size.width / totalMinutes
        val minDb = 10.0
        val maxDb = 90.0
        for (bin in bins) {
            if (bin.micBlocked) {
                drawRect(
                    color = Blocked.copy(alpha = 0.35f),
                    topLeft = Offset(bin.minuteIndex * barWidth, 0f),
                    size = Size(maxOf(barWidth, 1f), size.height),
                )
                continue
            }
            val ratio = ((bin.maxDb - minDb) / (maxDb - minDb)).toFloat().coerceIn(0.02f, 1f)
            val h = size.height * ratio
            drawRect(
                color = if (bin.hasEvent) SnoreLoud else Quiet,
                topLeft = Offset(bin.minuteIndex * barWidth, size.height - h),
                size = Size(maxOf(barWidth * 0.8f, 1f), h),
            )
        }
    }
}
