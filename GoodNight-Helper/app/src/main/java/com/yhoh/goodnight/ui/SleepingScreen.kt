package com.yhoh.goodnight.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yhoh.goodnight.data.NightSummary
import com.yhoh.goodnight.recording.RecordingState
import com.yhoh.goodnight.ui.theme.Blocked
import com.yhoh.goodnight.ui.theme.Quiet
import com.yhoh.goodnight.ui.theme.SnoreLoud
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")

/** 수면 중 화면: 아주 어둡게, 시계와 소리 크기 막대만 보여준다 */
@Composable
fun SleepingScreen(status: RecordingState.Status, onStop: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var lastTouch by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var stopping by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    // 30초 동안 만지지 않으면 화면을 거의 안 보이게 어둡게 한다
    val dim by animateFloatAsState(if (now - lastTouch > 30_000) 0.15f else 1f, label = "dim")

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures(onPress = { lastTouch = System.currentTimeMillis() }) },
    ) {
        Column(
            Modifier.fillMaxSize().padding(24.dp).alpha(dim),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(LocalTime.now().format(clockFormat), fontSize = 64.sp, fontWeight = FontWeight.Light, color = Color.White)
            Text(
                "녹음 ${NightSummary.formatDuration(now - status.startTime)}",
                color = Color.White.copy(alpha = 0.7f),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    status.micBlocked -> "마이크가 다른 앱에 막혀 있어요"
                    status.armed -> "소리 이벤트 ${status.eventCount}번"
                    else -> "잠들기 전 대기 중이에요"
                },
                color = if (status.micBlocked) Blocked else Color.White.copy(alpha = 0.7f),
            )
            Spacer(Modifier.height(32.dp))
            LevelBar(status.currentDb, status.baselineDb)
            Spacer(Modifier.height(64.dp))
            Box(
                Modifier
                    .size(140.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = { lastTouch = System.currentTimeMillis() },
                            onLongPress = {
                                if (!stopping) {
                                    stopping = true
                                    onStop()
                                }
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (stopping) "정리 중…" else "일어났어요\n(길게 누르기)",
                    color = Color.White,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                )
            }
        }
    }
}

/** 현재 소리 크기 막대. 0~90 상대 dB를 가로 막대로 그린다 */
@Composable
private fun LevelBar(db: Double, baseline: Double?) {
    val fraction = (db / 90.0).toFloat().coerceIn(0f, 1f)
    val loud = baseline != null && db >= baseline + 10
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth(0.8f)
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color.White.copy(alpha = 0.1f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (loud) SnoreLoud else Quiet),
            )
        }
        Text("소리 크기 ${db.toInt()} dB", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
    }
}
