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
 * 보기 중에서 하나 고르는 문제 (문법·문장 듣기에만 쓴다. 단어 퀴즈는 객관식으로 내지 않는다).
 * - 문장 듣고 뜻 고르기: listen = true, prompt는 정답 확인 뒤에만 보여 준다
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

/**
 * 단어 빈칸 말하기 문제 (객관식 아님).
 * 빈칸이 있는 문장과 한국어 뜻을 보고 문장 전체를 소리 내어 말하면,
 * 음성 인식 결과에서 빈칸 자리의 단어를 채점한다. 마이크를 못 쓰면 직접 입력한다.
 */
data class SpeakClozeQuestion(
    override val section: Section,
    val word: Word,
    /** 빈칸으로 바꾼 문장 */
    val prompt: String,
) : Question {
    override val itemId: String get() = word.id
    override val itemKind: ItemKind get() = ItemKind.WORD
    override val area: Area get() = Area.WORD
    override val type: String get() = QuestionType.SPEAK_CLOZE
    val sentence: Sentence get() = word.sentence
    val answer: String get() = word.form

    /** 정답 기회 (첫 번째가 틀리면 한 번 더 말할 수 있다) */
    val maxTries: Int get() = 2
}

/** 문장 말하기 문제의 종류 */
enum class SpeakMode(val instruction: String, val type: String) {
    /** 듣고 똑같이 따라 말하기 (영어 문장이 보인다) */
    REPEAT("듣고 똑같이 따라 말하세요", "speak_repeat"),
    /** 한국어 뜻을 보고 영어로 말하기 (힌트를 누르면 영어가 보인다) */
    TRANSLATE("한국어 뜻을 보고 영어로 말하세요", "speak_translate"),
    /** 대화문에서 B 역할 말하기 (A의 말은 소리로 들려준다) */
    ROLEPLAY("대화에서 B가 되어 말하세요", "speak_roleplay"),
}

/**
 * 문장 전체를 말하는 문제 (말하기 영역).
 * 음성 인식 결과와 정답 문장을 단어 단위로 비교해 80% 이상 맞으면 정답.
 */
data class SpeakSentenceQuestion(
    override val section: Section,
    override val itemId: String?,
    override val itemKind: ItemKind,
    val sentence: Sentence,
    val mode: SpeakMode,
    /** 대화 역할일 때 앞의 대화 (마지막 줄이 A가 방금 한 말) */
    val context: List<DialogueLine> = emptyList(),
) : Question {
    override val area: Area get() = Area.SPEAKING
    override val type: String get() = mode.type
    val maxTries: Int get() = 2
}

/** 문제 종류 이름 (기록용) */
object QuestionType {
    const val SPEAK_CLOZE = "speak_cloze"
    const val ARRANGE = "arrange"
    const val DICTATION = "dictation"
    const val FIND_ERROR = "find_error"
    const val CHOOSE_CORRECT = "choose_correct"
    const val LISTEN_SENTENCE = "listen_sentence"
}
