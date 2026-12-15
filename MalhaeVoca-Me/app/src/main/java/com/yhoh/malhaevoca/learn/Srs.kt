package com.yhoh.malhaevoca.learn

/**
 * 간격 반복 복습 규칙 (명세 5장).
 * 맞히면 한 단계 올라가고, 틀리면 1단계로 내려간다.
 * 단계별로 다음 복습까지 기다리는 시간이 정해져 있다.
 */
object Srs {
    const val MAX_STAGE = 6
    private const val MINUTE = 60_000L
    private const val DAY = 24 * 60 * MINUTE

    /** 단계 0~6의 다음 복습까지 시간 (밀리초) */
    val intervals: List<Long> = listOf(
        10 * MINUTE, // 0: 같은 코스 안에서 다시
        1 * DAY,
        3 * DAY,
        7 * DAY,
        14 * DAY,
        30 * DAY,
        60 * DAY,
    )

    data class Result(val stage: Int, val dueAt: Long)

    /** 처음 배운 항목: 0단계, 10분 뒤 복습 */
    fun firstSeen(now: Long) = Result(0, now + intervals[0])

    fun next(stage: Int, correct: Boolean, now: Long): Result {
        val newStage = if (correct) (stage + 1).coerceAtMost(MAX_STAGE) else 1
        return Result(newStage, now + intervals[newStage])
    }

    /** 6단계에 오른 항목은 "익힌" 것으로 센다 */
    fun isMastered(stage: Int) = stage >= MAX_STAGE
}
