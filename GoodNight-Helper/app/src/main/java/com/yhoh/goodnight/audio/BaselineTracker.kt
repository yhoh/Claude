package com.yhoh.goodnight.audio

/**
 * 방의 평소 소음(기준 소음)을 추적한다.
 *
 * 최근 [windowSeconds]초 동안의 1초 단위 소리 크기 중 하위 [percentile] 값을 기준으로 삼는다.
 * 에어컨, 선풍기처럼 계속 나는 소리는 기준에 들어가고, 코골이처럼 띄엄띄엄 나는 소리는 빠진다.
 */
class BaselineTracker(
    private val windowSeconds: Int = 300,
    private val percentile: Double = 0.2,
) {
    private val values = ArrayDeque<Double>()

    fun add(db: Double) {
        values.addLast(db)
        while (values.size > windowSeconds) values.removeFirst()
    }

    /** 아직 기록이 없으면 null */
    fun baseline(): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val index = ((sorted.size - 1) * percentile).toInt()
        return sorted[index]
    }
}
