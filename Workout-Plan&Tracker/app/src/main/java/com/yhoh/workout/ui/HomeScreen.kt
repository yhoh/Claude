package com.yhoh.workout.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yhoh.workout.data.ExerciseSummary
import com.yhoh.workout.data.RoutineProgress
import com.yhoh.workout.data.describeTarget
import com.yhoh.workout.data.describe
import com.yhoh.workout.todayGreeting
import java.time.LocalDate

// 첫 화면: 오늘 한 운동 요약
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    today: LocalDate,
    summaries: List<ExerciseSummary>,
    todayRoutine: List<RoutineProgress>,
    onOpenRoutine: () -> Unit,
    onAddWorkout: () -> Unit,
    onOpenExercise: (String) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("맨몸 운동") },
                actions = {
                    IconButton(onClick = onOpenRoutine) {
                        Icon(Icons.Filled.DateRange, contentDescription = "주간 루틴")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddWorkout,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("운동 기록하기") },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(todayGreeting(today), style = MaterialTheme.typography.titleMedium)
            }
            item {
                Text("오늘의 루틴", style = MaterialTheme.typography.titleLarge)
                if (todayRoutine.isEmpty()) {
                    TextButton(onClick = onOpenRoutine) { Text("오늘은 루틴이 없어요. 주간 루틴 짜기 →") }
                } else {
                    val done = todayRoutine.count { it.isDone }
                    Text(
                        "${todayRoutine.size}개 중 ${done}개 완료",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(todayRoutine, key = { "routine-${it.item.id}" }) { progress ->
                RoutineRow(progress, onClick = { onOpenExercise(progress.exercise.id) })
            }
            item {
                Spacer(Modifier.height(8.dp))
                Text("오늘 기록", style = MaterialTheme.typography.titleLarge)
            }
            if (summaries.isEmpty()) {
                item {
                    Text(
                        "아직 오늘 기록이 없어요.\n아래 [운동 기록하기]를 눌러 시작해 보세요.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            } else {
                items(summaries, key = { "summary-${it.exercise.id}" }) { summary ->
                    SummaryCard(summary, onClick = { onOpenExercise(summary.exercise.id) })
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(summary: ExerciseSummary, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExerciseFigure(summary.exercise, Modifier.size(56.dp), animate = false)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(summary.exercise.name, style = MaterialTheme.typography.titleMedium)
                Text(summary.describe(), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun RoutineRow(progress: RoutineProgress, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExerciseFigure(progress.exercise, Modifier.size(48.dp), animate = false)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(progress.exercise.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    "목표 ${progress.item.describeTarget(progress.exercise)} · ${progress.doneSets}/${progress.item.targetSets}세트",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (progress.isDone) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = "완료",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
