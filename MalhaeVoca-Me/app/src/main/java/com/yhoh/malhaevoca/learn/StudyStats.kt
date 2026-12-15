package com.yhoh.malhaevoca.learn

import java.time.LocalDate

object StudyStats {
    /** 오늘(또는 어제)까지 며칠 연속으로 공부했는지 */
    fun streak(days: Collection<LocalDate>, today: LocalDate): Int {
        val set = days.toSet()
        var day = if (today in set) today else today.minusDays(1)
        var count = 0
        while (day in set) {
            count++
            day = day.minusDays(1)
        }
        return count
    }

    /**
     * 정답률이 가장 낮은 영역. 3문제 이상 풀었고 정답률이 70% 미만일 때만.
     * 다음 날 복습 문제를 이 영역으로 더 많이 내서 균형을 맞춘다.
     */
    fun weakArea(scores: Map<Area, AreaScore>): Area? =
        scores.filter { it.value.total >= 3 && it.value.accuracy < 0.7 }
            .minByOrNull { it.value.accuracy }?.key

    /**
     * 복습 단계 갱신 규칙.
     * 한 코스에서 같은 항목을 여러 번 물어도 첫 답으로만 단계를 올린다. 나중에 틀리면 1단계로 내린다.
     * @return 바뀔 값, 바뀌지 않으면 null
     */
    fun reviewUpdate(currentStage: Int?, answeredThisCourse: Boolean, correct: Boolean, now: Long): Srs.Result? {
        if (currentStage == null) return Srs.next(Srs.firstSeen(now).stage, correct, now)
        if (!answeredThisCourse) return Srs.next(currentStage, correct, now)
        return if (correct) null else Srs.next(currentStage, false, now)
    }
}
