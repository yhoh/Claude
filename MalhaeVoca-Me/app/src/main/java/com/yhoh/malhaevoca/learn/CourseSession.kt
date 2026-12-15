package com.yhoh.malhaevoca.learn

/** 영역별 정답 수 */
data class AreaScore(val correct: Int = 0, val total: Int = 0) {
    val accuracy: Double get() = if (total == 0) 0.0 else correct.toDouble() / total
    operator fun plus(o: AreaScore) = AreaScore(correct + o.correct, total + o.total)
}

/**
 * 진행 중인 코스 하나.
 * 틀린 문제는 코스 끝에 한 번 더 낸다 (말해보카의 "10분 뒤 다시").
 * 영역별 정답률은 처음 푼 결과만 센다.
 */
class CourseSession(steps: List<Step>) {
    private val queue: MutableList<Step> = steps.toMutableList()
    private val retry: MutableList<Boolean> = MutableList(steps.size) { false }
    private val scores = mutableMapOf<Area, AreaScore>()
    private val answeredItems = mutableSetOf<String>()

    var index: Int = 0
        private set

    val current: Step? get() = queue.getOrNull(index)
    val total: Int get() = queue.size
    val finished: Boolean get() = index >= queue.size
    val isRetry: Boolean get() = retry.getOrElse(index) { false }
    val areaScores: Map<Area, AreaScore> get() = scores.toMap()

    /** 이 코스에서 이미 답한 항목인지 (복습 단계는 코스마다 첫 답으로만 올린다) */
    fun alreadyAnswered(itemId: String) = itemId in answeredItems

    /** 현재 문제에 답했을 때 부른다 */
    fun answer(correct: Boolean) {
        val q = current as? Question ?: return
        if (!isRetry) {
            scores[q.area] = (scores[q.area] ?: AreaScore()) + AreaScore(if (correct) 1 else 0, 1)
            if (!correct) {
                queue += q
                retry += true
            }
        }
        q.itemId?.let { answeredItems += it }
    }

    fun next() {
        if (!finished) index++
    }
}
