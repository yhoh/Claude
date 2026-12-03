package com.yhoh.workout.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.yhoh.workout.data.Exercise
import com.yhoh.workout.data.ExerciseSummary
import com.yhoh.workout.data.MeasureType
import com.yhoh.workout.data.RoutineItem
import com.yhoh.workout.data.describeTarget
import com.yhoh.workout.data.describe
import com.yhoh.workout.data.formatAmount
import com.yhoh.workout.data.suggestedAmount
import kotlinx.coroutines.delay

// 운동 상세: 움직이는 그림, 방법 설명, 동영상 링크, 세트 기록
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseDetailScreen(
    exercise: Exercise,
    todaySummary: ExerciseSummary?,
    routineTarget: RoutineItem?,
    onBack: () -> Unit,
    onAddSet: (Int) -> Unit,
    onDeleteSet: (Long) -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(exercise.name) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                ExerciseFigure(
                    exercise,
                    Modifier.fillMaxWidth().aspectRatio(1.4f).padding(8.dp),
                )
            }
            Text(
                "${exercise.category.label} · ${exercise.summary}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            RecordSection(exercise, todaySummary, routineTarget, onAddSet, onDeleteSet)

            Text("하는 방법", style = MaterialTheme.typography.titleMedium)
            exercise.steps.forEachIndexed { index, step ->
                Row {
                    Text("${index + 1}.", modifier = Modifier.width(24.dp))
                    Text(step, style = MaterialTheme.typography.bodyLarge)
                }
            }
            OutlinedButton(
                onClick = { uriHandler.openUri(exercise.videoUrl()) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("유튜브에서 자세 영상 보기")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun RecordSection(
    exercise: Exercise,
    todaySummary: ExerciseSummary?,
    routineTarget: RoutineItem?,
    onAddSet: (Int) -> Unit,
    onDeleteSet: (Long) -> Unit,
) {
    val measure = exercise.measure
    val lastAmount = todaySummary?.sets?.lastOrNull()?.amount
    var amount by rememberSaveable(exercise.id) { mutableIntStateOf(suggestedAmount(measure, lastAmount, routineTarget?.targetAmount)) }
    val step = if (measure == MeasureType.REPS) 1 else 5

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("오늘 기록", style = MaterialTheme.typography.titleMedium)
            if (routineTarget != null) {
                val done = todaySummary?.setCount ?: 0
                Text(
                    "오늘 루틴 목표: ${routineTarget.describeTarget(exercise)} (${done}/${routineTarget.targetSets}세트)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            // 값 조절: - [값] +
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth(),
            ) {
                FilledTonalButton(onClick = { amount = (amount - step).coerceAtLeast(1) }) { Text("−") }
                Text(
                    formatAmount(measure, amount),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                FilledTonalButton(onClick = { amount += step }) { Text("+") }
            }

            if (measure == MeasureType.SECONDS) {
                Stopwatch(onStop = { seconds -> if (seconds > 0) amount = seconds })
            }

            Button(onClick = { onAddSet(amount) }, modifier = Modifier.fillMaxWidth()) {
                Text("세트 추가")
            }

            if (todaySummary != null && todaySummary.sets.isNotEmpty()) {
                Text(todaySummary.describe(), style = MaterialTheme.typography.titleSmall)
                todaySummary.sets.forEachIndexed { index, set ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${index + 1}세트  ${formatAmount(measure, set.amount)}",
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { onDeleteSet(set.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "${index + 1}세트 삭제")
                        }
                    }
                }
            }
        }
    }
}

// 버티기 운동용 초시계. 정지하면 잰 시간을 기록 값으로 넣는다.
@Composable
private fun Stopwatch(onStop: (Int) -> Unit) {
    var running by rememberSaveable { mutableStateOf(false) }
    var elapsed by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(running) {
        while (running) {
            delay(1_000)
            elapsed += 1
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        OutlinedButton(onClick = {
            if (running) {
                running = false
                onStop(elapsed)
            } else {
                elapsed = 0
                running = true
            }
        }) {
            Text(if (running) "타이머 정지" else "타이머 시작")
        }
        Text(
            if (running || elapsed > 0) formatAmount(MeasureType.SECONDS, elapsed) else "버틴 시간을 재 보세요",
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}
