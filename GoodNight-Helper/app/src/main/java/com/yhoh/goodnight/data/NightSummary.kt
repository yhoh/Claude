package com.yhoh.goodnight.data

/**
 * 그래프와 요약에 쓰는 계산. 안드로이드에 의존하지 않아 단위 테스트할 수 있다.
 */
object NightSummary {

    /** 1분 묶음 하나: 평균·최대 소리 크기, 이벤트가 있었는지, 마이크가 막혔는지(절반 이상 무음) */
    data class MinuteBin(
        val minuteIndex: Int,
        val avgDb: Double,
        val maxDb: Double,
        val hasEvent: Boolean,
        val micBlocked: Boolean = false,
    )

    /**
     * 1초 샘플을 1분 단위로 묶는다. 샘플이 없는 분은 빠진다.
     * @param samples (시각 ms, dB) 목록
     * @param events (시작 ms, 길이 초) 목록
     */
    fun minuteBins(
        startTime: Long,
        samples: List<Pair<Long, Double>>,
        events: List<Pair<Long, Long>>,
    ): List<MinuteBin> {
        val eventMinutes = HashSet<Int>()
        for ((start, seconds) in events) {
            val first = ((start - startTime) / 60_000).toInt()
            val last = ((start + seconds * 1000 - 1 - startTime) / 60_000).toInt()
            for (m in first..maxOf(first, last)) eventMinutes.add(m)
        }
        return samples
            .groupBy { ((it.first - startTime) / 60_000).toInt() }
            .toSortedMap()
            .map { (minute, list) ->
                val blocked = list.count { isBlocked(it.second) }
                MinuteBin(
                    minuteIndex = minute,
                    avgDb = list.sumOf { it.second } / list.size,
                    maxDb = list.maxOf { it.second },
                    hasEvent = minute in eventMinutes,
                    micBlocked = blocked * 2 > list.size,
                )
            }
    }

    /** 완전한 무음(0 dB)은 다른 앱이 마이크를 가져간 시간이다 */
    fun isBlocked(db: Double): Boolean = db <= 0.0

    /** 마이크가 막혀 있던 시간(초). 샘플은 1초에 하나 */
    fun blockedSeconds(dbs: List<Double>): Long = dbs.count { isBlocked(it) }.toLong()

    /** "7시간 05분" 형식 */
    fun formatDuration(millis: Long): String {
        val totalMinutes = (millis / 60_000).coerceAtLeast(0)
        val h = totalMinutes / 60
        val m = totalMinutes % 60
        return if (h > 0) "${h}시간 %02d분".format(m) else "${m}분"
    }

    /** 녹음 시간 중 소리 이벤트가 차지한 비율(%) */
    fun eventPercent(eventSeconds: Long, startTime: Long, endTime: Long): Int {
        val total = (endTime - startTime) / 1000
        if (total <= 0) return 0
        return ((eventSeconds * 100) / total).toInt().coerceIn(0, 100)
    }
}
