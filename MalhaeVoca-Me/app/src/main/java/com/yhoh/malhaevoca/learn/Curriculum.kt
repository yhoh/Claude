package com.yhoh.malhaevoca.learn

import org.json.JSONArray
import org.json.JSONObject

/** 영어 문장 하나와 한국어 뜻 */
data class Sentence(val en: String, val ko: String)

/** 단어 하나. form은 예문 속에 실제로 쓰인 모양(복수형 등), 없으면 en과 같다. */
data class Word(
    val id: String,
    val en: String,
    val ko: String,
    val pos: String,
    val sentence: Sentence,
    val form: String = en,
)

/** 문법 문제용: 맞는 문장과 일부러 틀리게 만든 문장 */
data class GrammarFix(val right: String, val wrong: String, val ko: String)

data class Grammar(
    val pattern: String,
    val explainKo: String,
    val examples: List<Sentence>,
    val fixes: List<GrammarFix>,
)

data class DialogueLine(val speaker: String, val en: String, val ko: String)

/** 유닛 하나 = 하루 코스 하나 */
data class Lesson(
    val unit: Int,
    val title: String,
    val grammar: Grammar,
    val words: List<Word>,
    val dialogue: List<DialogueLine>,
) {
    /** 문법 예문의 복습 항목 id (예: u03-g1) */
    fun grammarSentenceId(index: Int) = "u%02d-g%d".format(unit, index + 1)

    /** 대화문 문장의 복습 항목 id (예: u03-d2) */
    fun dialogueSentenceId(index: Int) = "u%02d-d%d".format(unit, index + 1)
}

/** 레벨 하나의 학습 자료 전체 */
class Curriculum(val level: Int, val title: String, val lessons: List<Lesson>) {
    private val wordsById: Map<String, Word> = lessons.flatMap { it.words }.associateBy { it.id }
    private val sentencesById: Map<String, Sentence> = buildMap {
        for (lesson in lessons) {
            lesson.grammar.examples.forEachIndexed { i, s -> put(lesson.grammarSentenceId(i), s) }
            lesson.dialogue.forEachIndexed { i, d -> put(lesson.dialogueSentenceId(i), Sentence(d.en, d.ko)) }
        }
    }

    val allWords: List<Word> get() = wordsById.values.toList()

    fun word(id: String): Word? = wordsById[id]
    fun sentence(id: String): Sentence? = sentencesById[id]
    fun lesson(unit: Int): Lesson? = lessons.firstOrNull { it.unit == unit }

    /** 이 단어가 들어 있는 유닛 번호 */
    fun unitOfWord(id: String): Int? = lessons.firstOrNull { l -> l.words.any { it.id == id } }?.unit

    companion object {
        /** assets/curriculum/levelN.json 내용을 읽는다 */
        fun parse(json: String): Curriculum {
            val root = JSONObject(json)
            val units = root.getJSONArray("units")
            val lessons = (0 until units.length()).map { parseLesson(units.getJSONObject(it)) }
            return Curriculum(root.getInt("level"), root.getString("title"), lessons)
        }

        private fun parseLesson(o: JSONObject): Lesson {
            val g = o.getJSONObject("grammar")
            val grammar = Grammar(
                pattern = g.getString("pattern"),
                explainKo = g.getString("explainKo"),
                examples = g.getJSONArray("examples").objects().map { it.sentence() },
                fixes = g.optJSONArray("fixes")?.objects()?.map {
                    GrammarFix(it.getString("right"), it.getString("wrong"), it.getString("ko"))
                } ?: emptyList(),
            )
            val words = o.getJSONArray("words").objects().map {
                val en = it.getString("en")
                Word(
                    id = it.getString("id"),
                    en = en,
                    ko = it.getString("ko"),
                    pos = it.getString("pos"),
                    sentence = it.getJSONObject("sentence").sentence(),
                    form = it.optString("form", "").ifEmpty { en },
                )
            }
            val dialogue = o.getJSONArray("dialogue").objects().map {
                DialogueLine(it.getString("speaker"), it.getString("en"), it.getString("ko"))
            }
            return Lesson(o.getInt("unit"), o.getString("title"), grammar, words, dialogue)
        }

        private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
        private fun JSONObject.sentence() = Sentence(getString("en"), getString("ko"))
    }
}
