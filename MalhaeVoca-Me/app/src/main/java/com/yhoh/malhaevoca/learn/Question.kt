package com.yhoh.malhaevoca.learn

/** 정답률을 따로 세는 학습 영역 */
enum class Area(val label: String) {
    WORD("단어"),
    GRAMMAR("문법"),
    LISTENING("듣기"),
    SPEAKING("말하기"),
}

/** 하루 코스 안의 구간 (명세 4장 순서) */
enum class Section(val label: String) {
    REVIEW("복습"),
    WORDS("새 단어"),
    GRAMMAR("문법"),
    LISTENING("듣기"),
    SPEAKING("말하기"),
}

/** 복습 항목 종류 */
enum class ItemKind { WORD, SENTENCE }

/** 코스 안의 한 화면. 소개 카드와 문제가 있다. */
sealed interface Step {
    val section: Section
}

/** 새 단어 소개 카드 (채점 없음) */
data class WordCard(override val section: Section, val word: Word) : Step

/** 문법 설명 카드 (채점 없음) */
data class GrammarCard(override val section: Section, val lesson: Lesson) : Step

/** 채점하는 문제 */
sealed interface Question : Step {
    /** 복습 단계를 올리고 내릴 항목. 없으면 기록만 한다 */
    val itemId: String?
    val itemKind: ItemKind
    val area: Area
    val type: String
}

/**
 * 보기 중에서 하나 고르는 문제.
 * - 문장 빈칸 채우기: prompt = 빈칸 문장, hint = 한국어 뜻
 * - 뜻 고르기: prompt = 영어 단어
 * - 듣고 고르기: listen = true, prompt는 정답 확인 뒤에만 보여 준다
 * - 틀린 단어 고르기: 보기 = 틀린 문장의 단어들
 * - 맞는 문장 고르기: 보기 = 맞는 문장과 틀린 문장
 */
data class ChoiceQuestion(
    override val section: Section,
    override val itemId: String?,
    override val itemKind: ItemKind,
    override val area: Area,
    override val type: String,
    val instruction: String,
    val prompt: String,
    val hint: String?,
    val options: List<String>,
    val answerIndex: Int,
    /** 정답을 확인한 뒤 들려주고 보여 줄 완성 문장 */
    val fullSentence: Sentence,
    /** 문제를 낼 때 소리로 들려줄 영어 (듣기 문제) */
    val listen: Boolean = false,
) : Question {
    fun isCorrect(chosen: Int) = chosen == answerIndex
}

/** 섞인 단어 카드를 순서대로 눌러 문장을 만드는 문제 */
data class ArrangeQuestion(
    override val section: Section,
    override val itemId: String?,
    override val itemKind: ItemKind,
    override val area: Area,
    override val type: String,
    val instruction: String,
    val sentence: Sentence,
    val cards: List<String>,
    /** true면 한국어 대신 소리를 듣고 배열한다 (받아쓰기) */
    val listen: Boolean = false,
) : Question {
    fun isCorrect(chosenCards: List<String>) =
        TextMatch.sameSentence(chosenCards.joinToString(" "), sentence.en)
}

/** 문제 종류 이름 (기록용) */
object QuestionType {
    const val CLOZE = "cloze"
    const val MEANING = "meaning"
    const val LISTEN_MEANING = "listen_meaning"
    const val ARRANGE = "arrange"
    const val DICTATION = "dictation"
    const val FIND_ERROR = "find_error"
    const val CHOOSE_CORRECT = "choose_correct"
    const val LISTEN_SENTENCE = "listen_sentence"
}
