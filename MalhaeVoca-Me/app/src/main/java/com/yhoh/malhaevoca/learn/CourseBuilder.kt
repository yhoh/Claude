package com.yhoh.malhaevoca.learn

import kotlin.random.Random

/** 오늘 복습할 차례가 된 항목 */
data class DueItem(val itemId: String, val kind: ItemKind)

/**
 * 하루 코스를 만든다 (명세 4장).
 * 복습 → 새 단어 → 문법 → 듣기 → 말하기 순서로, 한 코스 안에 모든 영역이 들어간다.
 */
class CourseBuilder(
    private val curriculum: Curriculum,
    private val random: Random = Random.Default,
) {
    private val sentencePool: List<Sentence> = curriculum.lessons.flatMap { lesson ->
        lesson.words.map { it.sentence } + lesson.grammar.examples + lesson.dialogue.map { Sentence(it.en, it.ko) }
    }.distinctBy { it.en }

    /**
     * @param weakArea 최근 정답률이 낮은 영역. 복습 문제를 이 영역 종류로 더 많이 낸다.
     */
    fun build(lesson: Lesson, due: List<DueItem>, weakArea: Area? = null): List<Step> {
        val steps = mutableListOf<Step>()
        steps += due.mapNotNull { reviewQuestion(it, weakArea) }
        steps += wordSection(lesson)
        steps += grammarSection(lesson)
        steps += listeningSection(lesson)
        steps += speakingSection(lesson)
        return steps
    }

    /** 복습만 하는 코스 (오늘 코스를 이미 마친 뒤 더 하고 싶을 때) */
    fun buildReviewOnly(due: List<DueItem>, weakArea: Area? = null): List<Step> =
        due.mapNotNull { reviewQuestion(it, weakArea) }

    // ---------- 구간별 ----------

    private fun wordSection(lesson: Lesson): List<Step> {
        val cards = lesson.words.map { WordCard(Section.WORDS, it) }
        // 단어 퀴즈는 객관식 없이: 빈칸 문장을 보고 문장 전체를 말해서 맞힌다
        val questions = lesson.words.shuffled(random).map { speakCloze(it, Section.WORDS) }
        return cards + questions
    }

    private fun grammarSection(lesson: Lesson): List<Step> {
        val steps = mutableListOf<Step>(GrammarCard(Section.GRAMMAR, lesson))
        lesson.grammar.examples.forEachIndexed { i, s ->
            steps += arrange(lesson.grammarSentenceId(i), s, Section.GRAMMAR, listen = false)
        }
        lesson.grammar.fixes.forEach { steps += fixQuestion(it) }
        return steps
    }

    private fun listeningSection(lesson: Lesson): List<Step> {
        val steps = mutableListOf<Step>()
        lesson.dialogue.forEachIndexed { i, line ->
            val id = lesson.dialogueSentenceId(i)
            val s = Sentence(line.en, line.ko)
            steps += if (i % 2 == 0) listenSentence(id, s, Section.LISTENING) else arrange(id, s, Section.LISTENING, listen = true)
        }
        // 새 단어가 들어간 예문 받아쓰기 2개
        lesson.words.shuffled(random).take(2).forEach { steps += wordDictation(it, Section.LISTENING) }
        return steps
    }

    /**
     * 말하기: 따라 말하기(새 단어 예문 2개, 문법 예문 1개) → 영어로 말하기(문법 예문 2개)
     * → 대화문 B 역할 말하기
     */
    private fun speakingSection(lesson: Lesson): List<Step> {
        val steps = mutableListOf<Step>()
        lesson.words.shuffled(random).take(2).forEach {
            steps += SpeakSentenceQuestion(Section.SPEAKING, it.id, ItemKind.WORD, it.sentence, SpeakMode.REPEAT)
        }
        val examples = lesson.grammar.examples.indices.shuffled(random)
        examples.take(1).forEach { i ->
            steps += SpeakSentenceQuestion(
                Section.SPEAKING, lesson.grammarSentenceId(i), ItemKind.SENTENCE, lesson.grammar.examples[i], SpeakMode.REPEAT,
            )
        }
        examples.drop(1).take(2).forEach { i ->
            steps += SpeakSentenceQuestion(
                Section.SPEAKING, lesson.grammarSentenceId(i), ItemKind.SENTENCE, lesson.grammar.examples[i], SpeakMode.TRANSLATE,
            )
        }
        lesson.dialogue.forEachIndexed { i, line ->
            if (i > 0 && line.speaker == "B") {
                steps += SpeakSentenceQuestion(
                    Section.SPEAKING, lesson.dialogueSentenceId(i), ItemKind.SENTENCE, Sentence(line.en, line.ko),
                    SpeakMode.ROLEPLAY, context = lesson.dialogue.take(i),
                )
            }
        }
        return steps
    }

    // ---------- 복습 ----------

    private fun reviewQuestion(item: DueItem, weakArea: Area?): Question? {
        // 약한 영역이 있으면 70% 확률로 그 영역 문제로 낸다
        val area = if (weakArea != null && random.nextDouble() < 0.7) weakArea else null
        return when (item.kind) {
            ItemKind.WORD -> {
                val w = curriculum.word(item.itemId) ?: return null
                // 단어 복습도 객관식 없이: 대부분 빈칸 말하기, 듣기가 약하면 예문 받아쓰기
                if (area == Area.LISTENING) wordDictation(w, Section.REVIEW) else speakCloze(w, Section.REVIEW)
            }
            ItemKind.SENTENCE -> {
                val s = curriculum.sentence(item.itemId) ?: return null
                when (area) {
                    Area.LISTENING -> if (random.nextBoolean()) arrange(item.itemId, s, Section.REVIEW, listen = true)
                    else listenSentence(item.itemId, s, Section.REVIEW)
                    Area.GRAMMAR -> arrange(item.itemId, s, Section.REVIEW, listen = false)
                    Area.SPEAKING -> speakSentence(item.itemId, s, if (random.nextBoolean()) SpeakMode.TRANSLATE else SpeakMode.REPEAT)
                    else -> when (random.nextInt(4)) {
                        0 -> arrange(item.itemId, s, Section.REVIEW, listen = false)
                        1 -> arrange(item.itemId, s, Section.REVIEW, listen = true)
                        2 -> speakSentence(item.itemId, s, SpeakMode.TRANSLATE)
                        else -> listenSentence(item.itemId, s, Section.REVIEW)
                    }
                }
            }
        }
    }

    // ---------- 문제 만들기 ----------

    private fun speakSentence(itemId: String, s: Sentence, mode: SpeakMode) =
        SpeakSentenceQuestion(Section.REVIEW, itemId, ItemKind.SENTENCE, s, mode)

    /** 단어 빈칸 말하기 */
    fun speakCloze(word: Word, section: Section): SpeakClozeQuestion {
        val blanked = TextMatch.blankOut(word.sentence.en, word.form) ?: word.sentence.en
        return SpeakClozeQuestion(section, word, blanked)
    }

    /** 단어 예문 받아쓰기 (복습 단계는 그 단어에 매긴다) */
    fun wordDictation(word: Word, section: Section): ArrangeQuestion =
        arrange(word.id, word.sentence, section, listen = true, kind = ItemKind.WORD)

    /** 단어 카드 배열 (listen = true면 받아쓰기) */
    fun arrange(
        itemId: String?,
        sentence: Sentence,
        section: Section,
        listen: Boolean,
        kind: ItemKind = ItemKind.SENTENCE,
    ): ArrangeQuestion {
        val cards = TextMatch.cards(sentence.en)
        var shuffled = cards.shuffled(random)
        // 섞었는데 원래 순서와 같으면 몇 번 더 섞는다
        repeat(5) { if (cards.size > 1 && shuffled == cards) shuffled = cards.shuffled(random) }
        return ArrangeQuestion(
            section = section, itemId = itemId, itemKind = kind,
            area = if (listen) Area.LISTENING else Area.GRAMMAR,
            type = if (listen) QuestionType.DICTATION else QuestionType.ARRANGE,
            instruction = if (listen) "듣고 들은 순서대로 단어를 누르세요" else "뜻에 맞게 단어를 순서대로 누르세요",
            sentence = sentence, cards = shuffled, listen = listen,
        )
    }

    /** 문장을 듣고 한국어 뜻 고르기 */
    fun listenSentence(itemId: String?, sentence: Sentence, section: Section): ChoiceQuestion {
        val others = sentencePool.filter { it.ko != sentence.ko && it.en != sentence.en }
            .shuffled(random).map { it.ko }.distinct().take(3)
        val (options, answer) = withAnswer(sentence.ko, others)
        return ChoiceQuestion(
            section = section, itemId = itemId, itemKind = ItemKind.SENTENCE, area = Area.LISTENING,
            type = QuestionType.LISTEN_SENTENCE, instruction = "듣고 알맞은 뜻을 고르세요",
            prompt = sentence.en, hint = null, options = options, answerIndex = answer,
            fullSentence = sentence, listen = true,
        )
    }

    /** 문법 틀린 곳 고르기, 단어 하나만 다른 게 아니면 맞는 문장 고르기 */
    fun fixQuestion(fix: GrammarFix): ChoiceQuestion {
        val right = Sentence(fix.right, fix.ko)
        val diff = TextMatch.singleDifference(fix.right, fix.wrong)
        if (diff != null) {
            return ChoiceQuestion(
                section = Section.GRAMMAR, itemId = null, itemKind = ItemKind.SENTENCE, area = Area.GRAMMAR,
                type = QuestionType.FIND_ERROR, instruction = "문장에서 틀린 단어를 고르세요",
                prompt = fix.wrong, hint = fix.ko, options = TextMatch.cards(fix.wrong), answerIndex = diff,
                fullSentence = right,
            )
        }
        val (options, answer) = withAnswer(fix.right, listOf(fix.wrong))
        return ChoiceQuestion(
            section = Section.GRAMMAR, itemId = null, itemKind = ItemKind.SENTENCE, area = Area.GRAMMAR,
            type = QuestionType.CHOOSE_CORRECT, instruction = "맞는 문장을 고르세요",
            prompt = fix.ko, hint = null, options = options, answerIndex = answer,
            fullSentence = right,
        )
    }

    // ---------- 보기 ----------

    private fun withAnswer(answer: String, others: List<String>): Pair<List<String>, Int> {
        val options = (others + answer).shuffled(random)
        return options to options.indexOf(answer)
    }
}
