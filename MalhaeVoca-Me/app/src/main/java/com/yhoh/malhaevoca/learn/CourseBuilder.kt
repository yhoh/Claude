package com.yhoh.malhaevoca.learn

import kotlin.random.Random

/** 오늘 복습할 차례가 된 항목 */
data class DueItem(val itemId: String, val kind: ItemKind)

/**
 * 하루 코스를 만든다 (명세 4장).
 * 복습 → 새 단어 → 문법 → 듣기 순서로, 한 코스 안에 모든 영역이 들어간다.
 * 말하기 구간은 3단계에서 음성 인식과 함께 넣는다.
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
        return steps
    }

    /** 복습만 하는 코스 (오늘 코스를 이미 마친 뒤 더 하고 싶을 때) */
    fun buildReviewOnly(due: List<DueItem>, weakArea: Area? = null): List<Step> =
        due.mapNotNull { reviewQuestion(it, weakArea) }

    // ---------- 구간별 ----------

    private fun wordSection(lesson: Lesson): List<Step> {
        val cards = lesson.words.map { WordCard(Section.WORDS, it) }
        // 같은 단어라도 문제 종류를 섞는다: 절반은 빈칸 채우기, 절반은 뜻 고르기
        val questions = lesson.words.shuffled(random).mapIndexed { i, w ->
            if (i % 2 == 0) cloze(w, Section.WORDS) else meaning(w, Section.WORDS, listen = false)
        }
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
        lesson.words.shuffled(random).take(2).forEach { steps += meaning(it, Section.LISTENING, listen = true) }
        return steps
    }

    // ---------- 복습 ----------

    private fun reviewQuestion(item: DueItem, weakArea: Area?): Question? {
        // 약한 영역이 있으면 70% 확률로 그 영역 문제로 낸다
        val area = if (weakArea != null && random.nextDouble() < 0.7) weakArea else null
        return when (item.kind) {
            ItemKind.WORD -> {
                val w = curriculum.word(item.itemId) ?: return null
                when (area) {
                    Area.LISTENING -> meaning(w, Section.REVIEW, listen = true)
                    Area.WORD -> cloze(w, Section.REVIEW)
                    else -> when (random.nextInt(3)) {
                        0 -> cloze(w, Section.REVIEW)
                        1 -> meaning(w, Section.REVIEW, listen = false)
                        else -> meaning(w, Section.REVIEW, listen = true)
                    }
                }
            }
            ItemKind.SENTENCE -> {
                val s = curriculum.sentence(item.itemId) ?: return null
                when (area) {
                    Area.LISTENING -> if (random.nextBoolean()) arrange(item.itemId, s, Section.REVIEW, listen = true)
                    else listenSentence(item.itemId, s, Section.REVIEW)
                    Area.GRAMMAR -> arrange(item.itemId, s, Section.REVIEW, listen = false)
                    else -> when (random.nextInt(3)) {
                        0 -> arrange(item.itemId, s, Section.REVIEW, listen = false)
                        1 -> arrange(item.itemId, s, Section.REVIEW, listen = true)
                        else -> listenSentence(item.itemId, s, Section.REVIEW)
                    }
                }
            }
        }
    }

    // ---------- 문제 만들기 ----------

    /** 문장 빈칸 채우기 */
    fun cloze(word: Word, section: Section): ChoiceQuestion {
        val blanked = TextMatch.blankOut(word.sentence.en, word.form) ?: word.sentence.en
        val others = distractors(word) { it.form }
        val (options, answer) = withAnswer(word.form, others)
        return ChoiceQuestion(
            section = section, itemId = word.id, itemKind = ItemKind.WORD, area = Area.WORD,
            type = QuestionType.CLOZE, instruction = "빈칸에 들어갈 단어를 고르세요",
            prompt = blanked, hint = word.sentence.ko, options = options, answerIndex = answer,
            fullSentence = word.sentence,
        )
    }

    /** 단어 뜻 고르기. listen = true면 소리만 듣고 고른다 */
    fun meaning(word: Word, section: Section, listen: Boolean): ChoiceQuestion {
        val others = distractors(word) { it.ko }
        val (options, answer) = withAnswer(word.ko, others)
        return ChoiceQuestion(
            section = section, itemId = word.id, itemKind = ItemKind.WORD,
            area = if (listen) Area.LISTENING else Area.WORD,
            type = if (listen) QuestionType.LISTEN_MEANING else QuestionType.MEANING,
            instruction = if (listen) "듣고 뜻을 고르세요" else "뜻을 고르세요",
            prompt = word.en, hint = null, options = options, answerIndex = answer,
            fullSentence = Sentence(word.en, word.ko), listen = listen,
        )
    }

    /** 단어 카드 배열 (listen = true면 받아쓰기) */
    fun arrange(itemId: String?, sentence: Sentence, section: Section, listen: Boolean): ArrangeQuestion {
        val cards = TextMatch.cards(sentence.en)
        var shuffled = cards.shuffled(random)
        // 섞었는데 원래 순서와 같으면 몇 번 더 섞는다
        repeat(5) { if (cards.size > 1 && shuffled == cards) shuffled = cards.shuffled(random) }
        return ArrangeQuestion(
            section = section, itemId = itemId, itemKind = ItemKind.SENTENCE,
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

    /** 오답 보기 3개: 품사가 같은 단어를 먼저 쓴다 */
    private fun distractors(word: Word, label: (Word) -> String): List<String> {
        val answer = label(word).lowercase()
        val candidates = curriculum.allWords.filter { it.id != word.id && label(it).lowercase() != answer }
        val samePos = candidates.filter { it.pos == word.pos }.shuffled(random)
        val rest = candidates.filter { it.pos != word.pos }.shuffled(random)
        return (samePos + rest).map(label).distinctBy { it.lowercase() }.take(3)
    }

    private fun withAnswer(answer: String, others: List<String>): Pair<List<String>, Int> {
        val options = (others + answer).shuffled(random)
        return options to options.indexOf(answer)
    }
}
