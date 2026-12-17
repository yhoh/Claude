package com.yhoh.malhaevoca.learn

import kotlin.random.Random

/** 오늘 복습할 차례가 된 항목 */
data class DueItem(val itemId: String, val kind: ItemKind)

/**
 * 하루 코스를 만든다 (명세 4장).
 * 복습 → 새 단어 → 문법 → 듣기 → 말하기 순서로, 한 코스 안에 모든 영역이 들어간다.
 * 구간마다 쉬움·보통·어려움 문제를 골고루 섞고, 쉬운 문제부터 어려운 문제 순서로 낸다.
 */
class CourseBuilder(
    private val curriculum: Curriculum,
    private val random: Random = Random.Default,
) {
    private val sentencePool: List<Sentence> = curriculum.lessons.flatMap { lesson ->
        lesson.words.map { it.sentence } + lesson.grammar.examples + lesson.dialogue.map { Sentence(it.en, it.ko) }
    }.distinctBy { it.en }

    /** 어려움 단어 배열 문제의 방해 카드로 쓸 단어들 */
    private val cardPool: List<String> = sentencePool.flatMap { TextMatch.cards(it.en) }.distinctBy { it.lowercase() }

    /**
     * 구간마다 문제 난이도를 쉬움·보통·어려움으로 골고루 나누고, 쉬운 문제부터 낸다.
     * @param weakArea 최근 정답률이 낮은 영역. 복습 문제를 이 영역 종류로 더 많이 낸다.
     */
    fun build(lesson: Lesson, due: List<DueItem>, weakArea: Area? = null): List<Step> {
        val steps = mutableListOf<Step>()
        steps += reviewSection(due, weakArea)
        steps += wordSection(lesson)
        steps += grammarSection(lesson)
        steps += listeningSection(lesson)
        steps += speakingSection(lesson)
        return steps
    }

    /** 복습만 하는 코스 (오늘 코스를 이미 마친 뒤 더 하고 싶을 때) */
    fun buildReviewOnly(due: List<DueItem>, weakArea: Area? = null): List<Step> = reviewSection(due, weakArea)

    // ---------- 구간별 ----------

    private fun reviewSection(due: List<DueItem>, weakArea: Area?): List<Question> {
        val levels = Difficulty.spread(due.size).shuffled(random)
        return due.mapIndexedNotNull { i, item -> reviewQuestion(item, weakArea, levels[i]) }
            .sortedBy { it.difficulty }
    }

    private fun wordSection(lesson: Lesson): List<Step> {
        val cards = lesson.words.map { WordCard(Section.WORDS, it) }
        // 단어 퀴즈는 객관식 없이: 빈칸 문장을 보고 문장 전체를 말해서 맞힌다
        val words = lesson.words.shuffled(random)
        val levels = Difficulty.spread(words.size)
        val questions = words.mapIndexed { i, w -> speakCloze(w, Section.WORDS, levels[i]) }
        return cards + questions
    }

    private fun grammarSection(lesson: Lesson): List<Step> {
        val questions = mutableListOf<Question>()
        val levels = Difficulty.spread(lesson.grammar.examples.size).shuffled(random)
        lesson.grammar.examples.forEachIndexed { i, s ->
            questions += arrange(lesson.grammarSentenceId(i), s, Section.GRAMMAR, listen = false, difficulty = levels[i])
        }
        // 틀린 곳 고르기는 보통과 어려움(뜻 숨김)을 번갈아
        lesson.grammar.fixes.forEachIndexed { i, fix ->
            questions += fixQuestion(fix, if (i % 2 == 0) Difficulty.NORMAL else Difficulty.HARD)
        }
        return listOf(GrammarCard(Section.GRAMMAR, lesson)) + questions.sortedBy { it.difficulty }
    }

    private fun listeningSection(lesson: Lesson): List<Step> {
        // 문제 거리: 대화문 줄마다 하나, 새 단어 예문 받아쓰기 2개
        val makers = mutableListOf<(Difficulty) -> Question>()
        lesson.dialogue.forEachIndexed { i, line ->
            val id = lesson.dialogueSentenceId(i)
            val s = Sentence(line.en, line.ko)
            val even = i % 2 == 0
            makers += { d ->
                if (even) listenSentence(id, s, Section.LISTENING, d)
                else arrange(id, s, Section.LISTENING, listen = true, difficulty = d)
            }
        }
        lesson.words.shuffled(random).take(2).forEach { w -> makers += { d -> wordDictation(w, Section.LISTENING, d) } }
        val levels = Difficulty.spread(makers.size).shuffled(random)
        return makers.mapIndexed { i, make -> make(levels[i]) }.sortedBy { it.difficulty }
    }

    /**
     * 말하기: 따라 말하기(쉬움: 새 단어 예문 2개, 문법 예문 1개) → 대화문 B 역할(보통)
     * → 영어로 말하기(어려움: 문법 예문 2개)
     */
    private fun speakingSection(lesson: Lesson): List<Step> {
        val steps = mutableListOf<SpeakSentenceQuestion>()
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
        return steps.sortedBy { it.difficulty }
    }

    // ---------- 복습 ----------

    private fun reviewQuestion(item: DueItem, weakArea: Area?, level: Difficulty): Question? {
        // 약한 영역이 있으면 70% 확률로 그 영역 문제로 낸다
        val area = if (weakArea != null && random.nextDouble() < 0.7) weakArea else null
        return when (item.kind) {
            ItemKind.WORD -> {
                val w = curriculum.word(item.itemId) ?: return null
                // 단어 복습도 객관식 없이: 대부분 빈칸 말하기, 듣기가 약하면 예문 받아쓰기
                if (area == Area.LISTENING) wordDictation(w, Section.REVIEW, level) else speakCloze(w, Section.REVIEW, level)
            }
            ItemKind.SENTENCE -> {
                val s = curriculum.sentence(item.itemId) ?: return null
                // 말하기 문제는 난이도에 맞는 종류로 (쉬움 따라 말하기, 그 밖에는 영어로 말하기)
                val speakMode = if (level == Difficulty.EASY) SpeakMode.REPEAT else SpeakMode.TRANSLATE
                when (area) {
                    Area.LISTENING -> if (random.nextBoolean()) arrange(item.itemId, s, Section.REVIEW, listen = true, difficulty = level)
                    else listenSentence(item.itemId, s, Section.REVIEW, level)
                    Area.GRAMMAR -> arrange(item.itemId, s, Section.REVIEW, listen = false, difficulty = level)
                    Area.SPEAKING -> speakSentence(item.itemId, s, speakMode)
                    else -> when (random.nextInt(4)) {
                        0 -> arrange(item.itemId, s, Section.REVIEW, listen = false, difficulty = level)
                        1 -> arrange(item.itemId, s, Section.REVIEW, listen = true, difficulty = level)
                        2 -> speakSentence(item.itemId, s, speakMode)
                        else -> listenSentence(item.itemId, s, Section.REVIEW, level)
                    }
                }
            }
        }
    }

    // ---------- 문제 만들기 ----------

    private fun speakSentence(itemId: String, s: Sentence, mode: SpeakMode) =
        SpeakSentenceQuestion(Section.REVIEW, itemId, ItemKind.SENTENCE, s, mode)

    /** 단어 빈칸 말하기 */
    fun speakCloze(word: Word, section: Section, difficulty: Difficulty = Difficulty.NORMAL): SpeakClozeQuestion {
        val blanked = TextMatch.blankOut(word.sentence.en, word.form) ?: word.sentence.en
        return SpeakClozeQuestion(section, word, blanked, difficulty)
    }

    /** 단어 예문 받아쓰기 (복습 단계는 그 단어에 매긴다) */
    fun wordDictation(word: Word, section: Section, difficulty: Difficulty = Difficulty.NORMAL): ArrangeQuestion =
        arrange(word.id, word.sentence, section, listen = true, kind = ItemKind.WORD, difficulty = difficulty)

    /**
     * 단어 카드 배열 (listen = true면 받아쓰기).
     * 쉬움은 앞부분 단어를 미리 놓아 주고, 어려움은 방해 카드 2장을 섞는다.
     */
    fun arrange(
        itemId: String?,
        sentence: Sentence,
        section: Section,
        listen: Boolean,
        kind: ItemKind = ItemKind.SENTENCE,
        difficulty: Difficulty = Difficulty.NORMAL,
    ): ArrangeQuestion {
        val words = TextMatch.cards(sentence.en)
        // 쉬움: 카드가 3장 이상이면 앞의 1/3 (최소 1장)을 미리 놓는다
        val prefilled = if (difficulty == Difficulty.EASY && words.size >= 3) words.take((words.size / 3).coerceAtLeast(1)) else emptyList()
        val cards = words.drop(prefilled.size)
        // 어려움: 문장에 없는 단어 2장을 섞는다
        val distractors = if (difficulty == Difficulty.HARD) {
            val own = words.map { it.lowercase() }.toSet()
            cardPool.filter { it.lowercase() !in own }.shuffled(random).take(2)
        } else emptyList()
        val all = cards + distractors
        var shuffled = all.shuffled(random)
        // 섞었는데 원래 순서와 같으면 몇 번 더 섞는다
        repeat(5) { if (all.size > 1 && shuffled == all) shuffled = all.shuffled(random) }
        return ArrangeQuestion(
            section = section, itemId = itemId, itemKind = kind,
            area = if (listen) Area.LISTENING else Area.GRAMMAR,
            type = if (listen) QuestionType.DICTATION else QuestionType.ARRANGE,
            instruction = if (listen) "듣고 들은 순서대로 단어를 누르세요" else "뜻에 맞게 단어를 순서대로 누르세요",
            sentence = sentence, cards = shuffled, listen = listen,
            difficulty = difficulty, prefilled = prefilled, distractors = distractors.size,
        )
    }

    /**
     * 문장을 듣고 한국어 뜻 고르기.
     * 쉬움은 보기 2개, 보통은 4개, 어려움은 길이가 비슷해 헷갈리는 문장 보기 4개.
     */
    fun listenSentence(
        itemId: String?,
        sentence: Sentence,
        section: Section,
        difficulty: Difficulty = Difficulty.NORMAL,
    ): ChoiceQuestion {
        val pool = sentencePool.filter { it.ko != sentence.ko && it.en != sentence.en }.shuffled(random)
        val length = TextMatch.cards(sentence.en).size
        val others = when (difficulty) {
            Difficulty.EASY -> pool.map { it.ko }.distinct().take(1)
            Difficulty.NORMAL -> pool.map { it.ko }.distinct().take(3)
            Difficulty.HARD -> pool.sortedBy { kotlin.math.abs(TextMatch.cards(it.en).size - length) }
                .map { it.ko }.distinct().take(3)
        }
        val (options, answer) = withAnswer(sentence.ko, others)
        return ChoiceQuestion(
            section = section, itemId = itemId, itemKind = ItemKind.SENTENCE, area = Area.LISTENING,
            type = QuestionType.LISTEN_SENTENCE, instruction = "듣고 알맞은 뜻을 고르세요",
            prompt = sentence.en, hint = null, options = options, answerIndex = answer,
            fullSentence = sentence, listen = true, difficulty = difficulty,
        )
    }

    /**
     * 문법 틀린 곳 고르기, 단어 하나만 다른 게 아니면 맞는 문장 고르기(쉬움).
     * 틀린 곳 고르기는 보통이면 뜻을 보여 주고, 어려움이면 뜻 없이 낸다.
     */
    fun fixQuestion(fix: GrammarFix, difficulty: Difficulty = Difficulty.NORMAL): ChoiceQuestion {
        val right = Sentence(fix.right, fix.ko)
        val diff = TextMatch.singleDifference(fix.right, fix.wrong)
        if (diff != null) {
            val level = if (difficulty == Difficulty.HARD) Difficulty.HARD else Difficulty.NORMAL
            return ChoiceQuestion(
                section = Section.GRAMMAR, itemId = null, itemKind = ItemKind.SENTENCE, area = Area.GRAMMAR,
                type = QuestionType.FIND_ERROR, instruction = "문장에서 틀린 단어를 고르세요",
                prompt = fix.wrong, hint = if (level == Difficulty.HARD) null else fix.ko,
                options = TextMatch.cards(fix.wrong), answerIndex = diff,
                fullSentence = right, difficulty = level,
            )
        }
        val (options, answer) = withAnswer(fix.right, listOf(fix.wrong))
        return ChoiceQuestion(
            section = Section.GRAMMAR, itemId = null, itemKind = ItemKind.SENTENCE, area = Area.GRAMMAR,
            type = QuestionType.CHOOSE_CORRECT, instruction = "맞는 문장을 고르세요",
            prompt = fix.ko, hint = null, options = options, answerIndex = answer,
            fullSentence = right, difficulty = Difficulty.EASY,
        )
    }

    // ---------- 보기 ----------

    private fun withAnswer(answer: String, others: List<String>): Pair<List<String>, Int> {
        val options = (others + answer).shuffled(random)
        return options to options.indexOf(answer)
    }
}
