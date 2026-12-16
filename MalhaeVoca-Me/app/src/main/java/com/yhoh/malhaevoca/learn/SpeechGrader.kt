package com.yhoh.malhaevoca.learn

/**
 * 말한 문장(음성 인식 결과)을 채점한다.
 * 빈칸 문제: 정답 문장과 들린 문장을 단어 단위로 맞춰 보고, 빈칸 자리에 정답 단어를 말했는지 본다.
 */
object SpeechGrader {
    /** 문장 전체를 말했다고 볼 최소 비율 (정답 문장 단어 중 들린 비율) */
    const val MIN_SENTENCE_SCORE = 50

    data class ClozeResult(
        /** 빈칸 자리에 정답 단어를 말했는지 */
        val blankCorrect: Boolean,
        /** 빈칸 자리에서 들린 말 (못 찾았으면 빈 문자열) */
        val blankHeard: String,
        /** 정답 문장 단어 중 들린 비율 0~100 */
        val sentenceScore: Int,
        /** 정답 문장의 단어별로 들렸는지 (화면에서 빠진 단어를 빨간색으로 표시) */
        val matched: List<Boolean>,
        /** 채점에 쓴 인식 결과 원문 */
        val heard: String,
        /** 키보드로 단어 하나만 입력한 답 (문장 길이 검사를 하지 않는다) */
        val singleWordAnswer: Boolean = false,
    ) {
        /** 문장을 거의 다 말하지 않았으면 채점하지 않고 다시 말하게 한다 */
        val tooShort: Boolean get() = sentenceScore < MIN_SENTENCE_SCORE && !singleWordAnswer
        val correct: Boolean get() = blankCorrect && !tooShort
    }

    /**
     * @param sentence 정답 문장 (예: "This is my mother.")
     * @param target 빈칸 단어 (예: "mother")
     * @param candidates 음성 인식이 준 후보들 (가장 그럴듯한 것부터)
     */
    fun gradeCloze(sentence: String, target: String, candidates: List<String>): ClozeResult {
        val results = candidates.filter { it.isNotBlank() }.map { gradeOne(sentence, target, it) }
        return results.maxWithOrNull(compareBy<ClozeResult>({ it.correct }, { it.blankCorrect }, { it.sentenceScore }))
            ?: ClozeResult(false, "", 0, List(normalize(sentence).size) { false }, "")
    }

    /**
     * 키보드로 입력한 답. 단어 하나만 입력했으면 그 단어만 비교하고,
     * 문장을 입력했으면 말한 것과 같은 방식으로 채점한다.
     */
    fun gradeTyped(sentence: String, target: String, typed: String): ClozeResult {
        val words = normalize(typed)
        val targetWords = normalize(target)
        if (words.size <= targetWords.size) {
            val ok = words == targetWords
            return ClozeResult(ok, typed.trim(), if (ok) 100 else 0, List(normalize(sentence).size) { ok }, typed, singleWordAnswer = true)
        }
        return gradeOne(sentence, target, typed)
    }

    private fun gradeOne(sentence: String, target: String, heardText: String): ClozeResult {
        val expected = normalize(sentence)
        val heard = normalize(heardText)
        val targetWords = normalize(target)
        val start = indexOfSub(expected, targetWords)
        val pairs = align(expected, heard) // expected 위치 → heard 위치
        val matched = expected.indices.map { it in pairs }
        val score = if (expected.isEmpty()) 0 else matched.count { it } * 100 / expected.size

        if (start < 0) return ClozeResult(false, "", score, matched, heardText)
        val blankRange = start until start + targetWords.size
        val blankCorrect = blankRange.all { it in pairs }

        // 빈칸 자리에서 실제로 들린 말: 빈칸 앞뒤로 맞춰진 단어 사이
        val blankHeard = if (blankCorrect) {
            targetWords.joinToString(" ")
        } else {
            val before = (start - 1 downTo 0).firstOrNull { it in pairs }?.let { pairs.getValue(it) } ?: -1
            val after = (blankRange.last + 1 until expected.size).firstOrNull { it in pairs }?.let { pairs.getValue(it) } ?: heard.size
            val from = (before + 1).coerceIn(0, heard.size)
            val to = after.coerceIn(from, heard.size)
            heard.subList(from, to).joinToString(" ")
        }
        return ClozeResult(blankCorrect, blankHeard, score, matched, heardText)
    }

    /** 문장 말하기 결과 */
    data class SentenceResult(
        /** 정답 문장 단어 중 들린 비율 0~100 */
        val score: Int,
        /** 정답 문장의 단어별로 들렸는지 (normalize 단위) */
        val matched: List<Boolean>,
        val heard: String,
    ) {
        val correct: Boolean get() = score >= PASS_SCORE
        /** 아무것도 안 들렸으면 채점하지 않고 다시 말하게 한다 */
        val empty: Boolean get() = heard.isBlank()
    }

    /** 문장 말하기 정답 기준 */
    const val PASS_SCORE = 80

    /**
     * 문장 전체 말하기(따라 말하기, 영어로 말하기, 대화 역할) 채점.
     * 정답 문장 단어 중 몇 %가 순서대로 들렸는지 본다. 덧붙인 말은 감점하지 않는다.
     */
    fun gradeSentence(sentence: String, candidates: List<String>): SentenceResult {
        val expected = normalize(sentence)
        return candidates.filter { it.isNotBlank() }.map { heardText ->
            val pairs = align(expected, normalize(heardText))
            val matched = expected.indices.map { it in pairs }
            val score = if (expected.isEmpty()) 0 else matched.count { it } * 100 / expected.size
            SentenceResult(score, matched, heardText)
        }.maxByOrNull { it.score } ?: SentenceResult(0, List(expected.size) { false }, "")
    }

    /** 최장 공통 부분열(LCS)로 두 단어 목록을 맞춘다 */
    private fun align(a: List<String>, b: List<String>): Map<Int, Int> {
        val dp = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) for (j in b.indices.reversed()) {
            dp[i][j] = if (a[i] == b[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
        }
        val pairs = mutableMapOf<Int, Int>()
        var i = 0
        var j = 0
        while (i < a.size && j < b.size) {
            when {
                a[i] == b[j] -> { pairs[i] = j; i++; j++ }
                dp[i + 1][j] >= dp[i][j + 1] -> i++
                else -> j++
            }
        }
        return pairs
    }

    private fun indexOfSub(list: List<String>, sub: List<String>): Int {
        if (sub.isEmpty()) return -1
        for (i in 0..list.size - sub.size) if (list.subList(i, i + sub.size) == sub) return i
        return -1
    }

    /**
     * 화면 표시용: 들린 말을 띄어쓰기 단위로 나누고, 빈칸 정답 단어인 조각에 true를 붙인다.
     * (줄임말·숫자도 정규화해서 비교: "10"은 ten과 같다)
     */
    fun highlight(text: String, target: String): List<Pair<String, Boolean>> {
        val targetWords = normalize(target)
        return text.split(Regex("\\s+")).filter { it.isNotEmpty() }.map { token ->
            val norm = normalize(token)
            token to (norm.isNotEmpty() && norm == targetWords)
        }
    }

    // ---------- 정규화 ----------

    private val contractions = mapOf(
        "i'm" to "i am", "you're" to "you are", "we're" to "we are", "they're" to "they are",
        "he's" to "he is", "she's" to "she is", "it's" to "it is", "that's" to "that is",
        "what's" to "what is", "who's" to "who is", "there's" to "there is", "here's" to "here is",
        "isn't" to "is not", "aren't" to "are not", "don't" to "do not", "doesn't" to "does not",
        "can't" to "can not", "cannot" to "can not", "let's" to "let us", "i'll" to "i will",
    )

    private val numbers = mapOf(
        "0" to "zero", "1" to "one", "2" to "two", "3" to "three", "4" to "four", "5" to "five",
        "6" to "six", "7" to "seven", "8" to "eight", "9" to "nine", "10" to "ten",
        "11" to "eleven", "12" to "twelve", "20" to "twenty", "30" to "thirty",
    )

    private val spellings = mapOf("ok" to "okay", "mum" to "mom")

    /** 소문자 단어 목록으로 바꾸고, 줄임말·숫자·철자 차이를 맞춘다 */
    fun normalize(text: String): List<String> =
        TextMatch.words(text).flatMap { w ->
            val word = spellings[w] ?: numbers[w] ?: w
            (contractions[word] ?: word).split(" ")
        }
}
