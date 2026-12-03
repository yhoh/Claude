package com.yhoh.workout.data

// 하루 기록을 운동별로 묶은 요약
data class ExerciseSummary(
    val exercise: Exercise,
    val sets: List<SetRecord>,
) {
    val setCount: Int get() = sets.size
    val total: Int get() = sets.sumOf { it.amount }
}

// 기록 목록을 운동별로 묶는다. 처음 기록한 운동이 위에 온다.
// 목록에 없는 운동(앱 업데이트로 빠진 운동 등)의 기록은 건너뛴다.
fun summarizeDay(records: List<SetRecord>, catalog: ExerciseCatalog = ExerciseCatalog): List<ExerciseSummary> =
    records
        .sortedBy { it.createdAt }
        .groupBy { it.exerciseId }
        .mapNotNull { (id, sets) -> catalog.find(id)?.let { ExerciseSummary(it, sets) } }

// 횟수 또는 시간을 사람이 읽기 좋은 글로 바꾼다. 예: "12회", "45초", "1분 30초"
fun formatAmount(measure: MeasureType, amount: Int): String = when (measure) {
    MeasureType.REPS -> "${amount}회"
    MeasureType.SECONDS -> {
        val minutes = amount / 60
        val seconds = amount % 60
        when {
            minutes == 0 -> "${seconds}초"
            seconds == 0 -> "${minutes}분"
            else -> "${minutes}분 ${seconds}초"
        }
    }
}

// 요약 한 줄. 예: "3세트 · 총 36회"
fun ExerciseSummary.describe(): String =
    "${setCount}세트 · 총 ${formatAmount(exercise.measure, total)}"

// 새 세트를 기록할 때 처음 보여 줄 값: 마지막 기록 → 루틴 목표 → 기본값 순서로 고른다.
fun suggestedAmount(measure: MeasureType, lastAmount: Int?, targetAmount: Int? = null): Int =
    lastAmount ?: targetAmount ?: when (measure) {
        MeasureType.REPS -> 10
        MeasureType.SECONDS -> 30
    }
