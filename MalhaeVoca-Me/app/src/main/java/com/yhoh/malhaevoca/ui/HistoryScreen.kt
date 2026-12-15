package com.yhoh.malhaevoca.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yhoh.malhaevoca.data.StudyDay
import com.yhoh.malhaevoca.learn.Area
import com.yhoh.malhaevoca.learn.AreaScore
import com.yhoh.malhaevoca.learn.ItemKind
import com.yhoh.malhaevoca.learn.Srs
import com.yhoh.malhaevoca.learn.StudyStats
import java.time.LocalDate
import java.time.YearMonth

/** 기록 탭: 달력, 누적 수치, 영역별 정답률 */
@Composable
fun HistoryScreen(vm: StudyViewModel) {
    val days by vm.studyDays.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val studied = days.map { LocalDate.parse(it.date) }.toSet()

    val words = items.filter { it.kind == ItemKind.WORD.name }
    val units = days.flatMap { d -> d.unitsDone.split(",").filter { it.isNotBlank() } }.toSet()
    val totalMinutes = days.sumOf { it.seconds } / 60

    // 최근 7일 영역별 정답률
    val weekAgo = today.minusDays(6)
    val recent = days.filter { !LocalDate.parse(it.date).isBefore(weekAgo) }
    val weekScores = Area.entries.associateWith { area ->
        recent.fold(AreaScore()) { acc, d -> acc + (d.scores()[area] ?: AreaScore()) }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("기록", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("🔥 ${StudyStats.streak(studied, today)}일 연속", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatBox("익힌 단어", "${words.count { Srs.isMastered(it.stage) }}", Modifier.weight(1f))
            StatBox("배운 단어", "${words.size}", Modifier.weight(1f))
            StatBox("배운 문법", "${units.size}", Modifier.weight(1f))
            StatBox("총 학습", "${totalMinutes}분", Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))

        MonthCalendar(YearMonth.from(today), studied, today)
        Spacer(Modifier.height(16.dp))

        Text("최근 7일 영역별 정답률", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Area.entries.forEach { area ->
            val s = weekScores[area] ?: AreaScore()
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                Text(area.label, modifier = Modifier.weight(0.25f))
                LinearProgressIndicator(progress = { s.accuracy.toFloat() }, modifier = Modifier.weight(0.55f))
                Text(percent(s.correct, s.total), modifier = Modifier.weight(0.2f).padding(start = 8.dp))
            }
        }
        if (weekScores[Area.SPEAKING]?.total == 0) {
            Text("말하기 문제는 다음 업데이트에서 추가돼요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
        Spacer(Modifier.height(16.dp))

        Text("날짜별 기록", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (days.isEmpty()) Text("아직 기록이 없어요.", color = MaterialTheme.colorScheme.outline)
        days.forEach { DayRow(it) }
    }
}

@Composable
private fun StatBox(label: String, value: String, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** 이번 달 달력. 공부한 날에 색을 칠한다 */
@Composable
private fun MonthCalendar(month: YearMonth, studied: Set<LocalDate>, today: LocalDate) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("${month.year}년 ${month.monthValue}월", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row {
                listOf("일", "월", "화", "수", "목", "금", "토").forEach {
                    Text(it, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                }
            }
            // 일요일 시작: 1일 앞의 빈칸 수
            val blank = month.atDay(1).dayOfWeek.value % 7
            val cells = List(blank) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
            cells.chunked(7).forEach { week ->
                Row {
                    for (i in 0 until 7) {
                        val date = week.getOrNull(i)
                        Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                            if (date != null) {
                                val done = date in studied
                                Box(
                                    Modifier.fillMaxSize().clip(CircleShape)
                                        .background(if (done) MaterialTheme.colorScheme.primary else Color.Transparent),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "${date.dayOfMonth}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (date == today) FontWeight.Bold else FontWeight.Normal,
                                        color = if (done) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayRow(day: StudyDay) {
    val s = day.scores()
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(
            "${day.date} · ${day.seconds / 60}분" + if (day.unitsDone.isNotBlank()) " · 유닛 ${day.unitsDone}" else "",
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            Area.entries.filter { (s[it]?.total ?: 0) > 0 }
                .joinToString("  ") { "${it.label} ${percent(s[it]!!.correct, s[it]!!.total)}" },
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
