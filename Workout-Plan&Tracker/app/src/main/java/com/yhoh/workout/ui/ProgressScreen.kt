package com.yhoh.workout.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yhoh.workout.data.DailyPoint
import com.yhoh.workout.data.Exercise
import com.yhoh.workout.data.MeasureType
import com.yhoh.workout.data.SetRecord
import com.yhoh.workout.data.dailyPoints
import com.yhoh.workout.data.exercisesWithRecords
import com.yhoh.workout.data.formatAmount
import com.yhoh.workout.data.progressStats
import com.yhoh.workout.data.shortDate

// 그래프에 보여 줄 값
private enum class Metric(val label: String) { TOTAL("하루 합계"), BEST_SET("한 세트 최고") }

// 그래프에 그릴 최근 운동일 수
private const val MAX_POINTS = 14

// 운동별 진척 그래프
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressScreen(
    records: List<SetRecord>,
    initialExerciseId: String?,
    onBack: () -> Unit,
) {
    val exercises = exercisesWithRecords(records)
    var selectedId by rememberSaveable { mutableStateOf(initialExerciseId) }
    var metric by rememberSaveable { mutableStateOf(Metric.TOTAL) }
    val exercise = exercises.firstOrNull { it.id == selectedId } ?: exercises.firstOrNull()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("진척 그래프") },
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (exercise == null) {
                Text("아직 기록이 없어요. 운동을 기록하면 여기에서 변화를 볼 수 있어요.")
                return@Column
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(exercises, key = { it.id }) { e ->
                    FilterChip(
                        selected = e.id == exercise.id,
                        onClick = { selectedId = e.id },
                        label = { Text(e.name) },
                    )
                }
            }
            ProgressContent(exercise, dailyPoints(records, exercise.id), metric, onMetricChange = { metric = it })
        }
    }
}

@Composable
private fun ProgressContent(
    exercise: Exercise,
    points: List<DailyPoint>,
    metric: Metric,
    onMetricChange: (Metric) -> Unit,
) {
    val stats = progressStats(points) ?: return
    val measure = exercise.measure
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatCard("운동한 날", "${stats.days}일", Modifier.weight(1f))
        StatCard("한 세트 최고", formatAmount(measure, stats.bestSet), Modifier.weight(1f))
    }
    val change = stats.change
    Text(
        when {
            stats.days < 2 -> "기록이 이틀 이상 쌓이면 처음과 비교해 드려요."
            change > 0 -> "처음보다 하루 합계가 ${formatAmount(measure, change)} 늘었어요!"
            change < 0 -> "처음보다 하루 합계가 ${formatAmount(measure, -change)} 줄었어요."
            else -> "처음과 하루 합계가 같아요."
        },
        style = MaterialTheme.typography.bodyLarge,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Metric.entries.forEach { m ->
            FilterChip(selected = m == metric, onClick = { onMetricChange(m) }, label = { Text(m.label) })
        }
    }
    val recent = points.takeLast(MAX_POINTS)
    Card(modifier = Modifier.fillMaxWidth()) {
        LineChart(
            points = recent,
            value = { if (metric == Metric.TOTAL) it.total else it.bestSet },
            measure = measure,
            modifier = Modifier.fillMaxWidth().height(240.dp).padding(16.dp),
        )
    }
    Text(
        "최근 ${recent.size}번의 운동일을 보여 줘요.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

// 꺾은선 그래프: 가로는 운동한 날(순서대로), 세로는 값
@Composable
private fun LineChart(
    points: List<DailyPoint>,
    value: (DailyPoint) -> Int,
    measure: MeasureType,
    modifier: Modifier = Modifier,
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 11.sp, color = labelColor)

    Canvas(modifier = modifier) {
        val values = points.map(value)
        val maxValue = (values.maxOrNull() ?: 0).coerceAtLeast(1)
        val bottomGap = 20.dp.toPx() // 아래쪽 날짜 글자 자리
        val topGap = 16.dp.toPx() // 위쪽 최고값 글자 자리
        val chartHeight = size.height - bottomGap - topGap
        fun x(i: Int) = if (points.size == 1) size.width / 2 else size.width * i / (points.size - 1)
        fun y(v: Int) = topGap + chartHeight * (1f - v.toFloat() / maxValue)

        // 바닥선과 최고값 선
        drawLine(gridColor, Offset(0f, y(0)), Offset(size.width, y(0)), 1.dp.toPx())
        drawLine(gridColor, Offset(0f, y(maxValue)), Offset(size.width, y(maxValue)), 1.dp.toPx())
        drawText(textMeasurer, formatAmount(measure, maxValue), Offset(0f, 0f), labelStyle)

        // 선과 점
        val path = Path()
        values.forEachIndexed { i, v ->
            if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v))
        }
        drawPath(path, lineColor, style = Stroke(width = 3.dp.toPx()))
        values.forEachIndexed { i, v -> drawCircle(lineColor, 5.dp.toPx(), Offset(x(i), y(v))) }

        // 첫날과 마지막 날 날짜
        if (points.isNotEmpty()) {
            val firstLabel = textMeasurer.measure(shortDate(points.first().date), labelStyle)
            drawText(firstLabel, topLeft = Offset(0f, size.height - firstLabel.size.height))
            if (points.size > 1) {
                val lastLabel = textMeasurer.measure(shortDate(points.last().date), labelStyle)
                drawText(
                    lastLabel,
                    topLeft = Offset(size.width - lastLabel.size.width, size.height - lastLabel.size.height),
                )
            }
        }
    }
}
