package com.yhoh.workout.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yhoh.workout.data.SetRecord
import com.yhoh.workout.data.currentStreak
import com.yhoh.workout.data.dayLabel
import com.yhoh.workout.data.describe
import com.yhoh.workout.data.monthGrid
import com.yhoh.workout.data.summarizeDay
import com.yhoh.workout.data.workoutDays
import java.time.LocalDate
import java.time.YearMonth

// 운동 기록 달력: 운동한 날을 색으로 표시하고, 날짜를 누르면 그날 기록을 보여 준다.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    today: LocalDate,
    records: List<SetRecord>,
    month: YearMonth,
    onMonthChange: (YearMonth) -> Unit,
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    onBack: () -> Unit,
    onOpenProgress: (String?) -> Unit,
) {
    val days = workoutDays(records)
    val monthDays = days.count { YearMonth.from(LocalDate.ofEpochDay(it)) == month }
    val streak = currentStreak(days, today)
    val selectedSummaries = summarizeDay(records.filter { it.epochDay == selectedDate.toEpochDay() })

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("운동 기록") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatCard("${month.monthValue}월 운동한 날", "${monthDays}일", Modifier.weight(1f))
                    StatCard("연속 운동", "${streak}일", Modifier.weight(1f))
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        MonthHeader(month, onMonthChange)
                        CalendarGrid(month, today, selectedDate, days, onSelectDate)
                    }
                }
            }
            item {
                Text(
                    "${selectedDate.monthValue}월 ${selectedDate.dayOfMonth}일 (${dayLabel(selectedDate.dayOfWeek.value)})",
                    style = MaterialTheme.typography.titleMedium,
                )
                if (selectedSummaries.isEmpty()) {
                    Text("이날은 기록이 없어요.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(selectedSummaries, key = { it.exercise.id }) { summary ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenProgress(summary.exercise.id) },
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        ExerciseFigure(summary.exercise, Modifier.size(48.dp), animate = false)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(summary.exercise.name, style = MaterialTheme.typography.titleMedium)
                            Text(summary.describe(), style = MaterialTheme.typography.bodyMedium)
                        }
                        Text("그래프 →", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            item {
                OutlinedButton(onClick = { onOpenProgress(null) }, modifier = Modifier.fillMaxWidth()) {
                    Text("운동별 진척 그래프 보기")
                }
            }
        }
    }
}

@Composable
fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun MonthHeader(month: YearMonth, onMonthChange: (YearMonth) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = { onMonthChange(month.minusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "이전 달")
        }
        Text(
            "${month.year}년 ${month.monthValue}월",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { onMonthChange(month.plusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "다음 달")
        }
    }
}

@Composable
private fun CalendarGrid(
    month: YearMonth,
    today: LocalDate,
    selected: LocalDate,
    workoutDays: Set<Long>,
    onSelect: (LocalDate) -> Unit,
) {
    // 요일 머리글
    Row(modifier = Modifier.fillMaxWidth()) {
        (1..7).forEach { day ->
            Text(
                dayLabel(day),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(vertical = 4.dp),
            )
        }
    }
    monthGrid(month).chunked(7).forEach { week ->
        Row(modifier = Modifier.fillMaxWidth()) {
            week.forEach { date ->
                Box(
                    modifier = Modifier.weight(1f).aspectRatio(1f).padding(3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (date != null) {
                        DayCell(
                            date = date,
                            worked = date.toEpochDay() in workoutDays,
                            isToday = date == today,
                            isSelected = date == selected,
                            onClick = { onSelect(date) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, worked: Boolean, isToday: Boolean, isSelected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var modifier = Modifier.fillMaxSize().clickable(onClick = onClick)
    // 운동한 날은 색을 채운 동그라미
    modifier = if (worked) modifier.background(colors.primary, CircleShape) else modifier
    // 선택한 날은 굵은 테두리, 오늘은 얇은 테두리
    modifier = when {
        isSelected -> modifier.border(3.dp, colors.tertiary, CircleShape)
        isToday -> modifier.border(1.dp, colors.primary, CircleShape)
        else -> modifier
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            "${date.dayOfMonth}",
            color = if (worked) colors.onPrimary else colors.onSurface,
            fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}
