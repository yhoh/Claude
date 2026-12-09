package com.yhoh.goodnight.audio

/**
 * 1초마다 들어오는 소리 크기를 보고 "소리 이벤트"(코골이, 잠꼬대 후보 구간)의 시작과 끝을 정한다.
 *
 * - 기준 소음보다 [thresholdDb] 이상 크면 이벤트 시작
 * - [endQuietSeconds]초 연속으로 조용하면 끝
 * - 한 이벤트는 최대 [maxSeconds]초. 넘으면 끊고, 계속 시끄러우면 다음 초에 새 이벤트로 시작
 * - [armed]가 false(잠들기 전 대기 시간)면 이벤트를 만들지 않는다
 */
class EventDetector(
    private val thresholdDb: Double = 10.0,
    private val endQuietSeconds: Int = 3,
    private val maxSeconds: Int = 60,
) {
    enum class Action { NONE, START, CONTINUE, END }

    /** 끝난 이벤트 정보. 초 단위는 녹음 시작부터 센 값 */
    data class Event(
        val startSecond: Long,
        val endSecond: Long, // 마지막으로 포함된 초 (포함)
        val peakDb: Double,
        val avgDb: Double,
        val baselineDb: Double,
    ) {
        val durationSeconds: Long get() = endSecond - startSecond + 1
    }

    private var active = false
    private var startSecond = 0L
    private var lastLoudSecond = 0L
    private var peak = 0.0
    private var sum = 0.0
    private var loudCount = 0
    private var baselineAtStart = 0.0

    /** 마지막으로 [Action.END]가 나왔을 때의 이벤트 */
    var lastEvent: Event? = null
        private set

    val isActive: Boolean get() = active

    fun process(second: Long, db: Double, baseline: Double, armed: Boolean = true): Action {
        val loud = db >= baseline + thresholdDb
        if (!active) {
            if (armed && loud) {
                active = true
                startSecond = second
                lastLoudSecond = second
                peak = db
                sum = db
                loudCount = 1
                baselineAtStart = baseline
                return Action.START
            }
            return Action.NONE
        }

        if (loud) {
            lastLoudSecond = second
            if (db > peak) peak = db
            sum += db
            loudCount++
        }
        val quietFor = second - lastLoudSecond
        val length = second - startSecond + 1
        if (quietFor >= endQuietSeconds || length >= maxSeconds || !armed) {
            finish(second)
            return Action.END
        }
        return Action.CONTINUE
    }

    /** 녹음을 멈출 때 진행 중인 이벤트를 마무리한다. 진행 중이 아니면 null */
    fun flush(lastSecond: Long): Event? {
        if (!active) return null
        finish(lastSecond)
        return lastEvent
    }

    private fun finish(endSecond: Long) {
        active = false
        lastEvent = Event(
            startSecond = startSecond,
            endSecond = endSecond,
            peakDb = peak,
            avgDb = if (loudCount > 0) sum / loudCount else peak,
            baselineDb = baselineAtStart,
        )
    }
}
