package com.yhoh.workout.data

import java.time.LocalDate
import java.time.YearMonth

// 운동한 날짜 모음 (epochDay)
fun workoutDays(records: List<SetRecord>): Set<Long> = records.mapTo(mutableSetOf()) { it.epochDay }

// 오늘(또는 오늘 쉬었다면 어제)부터 거꾸로 며칠 연속 운동했는지
fun currentStreak(days: Set<Long>, today: LocalDate): Int {
    var day = today.toEpochDay()
    if (day !in days) day -= 1 // 오늘 아직 안 했어도 어제까지 이어졌으면 연속으로 본다
    var count = 0
    while (day in days) {
        count++
        day--
    }
    return count
}

// 달력 칸: 월요일부터 시작하는 7칸 줄들. 앞뒤 빈칸은 null
fun monthGrid(month: YearMonth): List<LocalDate?> {
    val first = month.atDay(1)
    val leading = first.dayOfWeek.value - 1 // 월요일=0칸
    val cells = MutableList<LocalDate?>(leading) { null }
    for (d in 1..month.lengthOfMonth()) cells.add(month.atDay(d))
    while (cells.size % 7 != 0) cells.add(null)
    return cells
}

// 한 운동의 하루 기록 점 하나
data class DailyPoint(
    val epochDay: Long,
    val total: Int,
    val bestSet: Int,
    val sets: Int,
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(epochDay)
}

// 한 운동의 날짜별 합계와 한 세트 최고 기록 (날짜 순)
fun dailyPoints(records: List<SetRecord>, exerciseId: String): List<DailyPoint> =
    records
        .filter { it.exerciseId == exerciseId }
        .groupBy { it.epochDay }
        .map { (day, sets) ->
            DailyPoint(
                epochDay = day,
                total = sets.sumOf { it.amount },
                bestSet = sets.maxOf { it.amount },
                sets = sets.size,
            )
        }
        .sortedBy { it.epochDay }

// 기록이 있는 운동 목록 (가장 최근에 한 운동이 앞)
fun exercisesWithRecords(records: List<SetRecord>, catalog: ExerciseCatalog = ExerciseCatalog): List<Exercise> =
    records
        .groupBy { it.exerciseId }
        .mapValues { (_, sets) -> sets.maxOf { it.createdAt } }
        .entries
        .sortedByDescending { it.value }
        .mapNotNull { catalog.find(it.key) }

// 진척 요약
data class ProgressStats(
    val days: Int,
    val bestSet: Int,
    val latestTotal: Int,
    val firstTotal: Int,
) {
    val change: Int get() = latestTotal - firstTotal
}

fun progressStats(points: List<DailyPoint>): ProgressStats? {
    if (points.isEmpty()) return null
    return ProgressStats(
        days = points.size,
        bestSet = points.maxOf { it.bestSet },
        latestTotal = points.last().total,
        firstTotal = points.first().total,
    )
}

// 날짜 짧게. 예: 12/3
fun shortDate(date: LocalDate): String = "${date.monthValue}/${date.dayOfMonth}"
