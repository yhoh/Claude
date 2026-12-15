package com.yhoh.malhaevoca.learn

/** 영어 문장을 비교하기 위한 도구 */
object TextMatch {
    /** 대소문자와 문장부호를 무시하고 단어 목록으로 나눈다 (I'm 같은 줄임말은 그대로 둔다) */
    fun words(text: String): List<String> =
        Regex("[A-Za-z0-9']+").findAll(text.replace('’', '\'')).map { it.value.lowercase() }.toList()

    /** 단어 카드용: 띄어쓰기로 나누고 앞뒤 문장부호만 뗀다 (대소문자는 그대로) */
    fun cards(text: String): List<String> =
        text.split(" ").map { it.trim(',', '.', '!', '?') }.filter { it.isNotEmpty() }

    /** 두 문장이 단어 순서까지 같은지 */
    fun sameSentence(a: String, b: String): Boolean = words(a) == words(b)

    /** 문장에서 target 단어를 빈칸으로 바꾼다. 없으면 null */
    fun blankOut(sentence: String, target: String, blank: String = "_____"): String? {
        val regex = Regex("(?i)(?<![A-Za-z'])" + Regex.escape(target) + "(?![A-Za-z'])")
        return if (regex.containsMatchIn(sentence)) regex.replaceFirst(sentence, blank) else null
    }

    /** 단어 하나만 다른 두 문장에서 다른 위치를 찾는다. 하나가 아니면 null */
    fun singleDifference(right: String, wrong: String): Int? {
        val a = cards(right)
        val b = cards(wrong)
        if (a.size != b.size) return null
        val diff = a.indices.filter { !a[it].equals(b[it], ignoreCase = true) }
        return diff.singleOrNull()
    }
}
