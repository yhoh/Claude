package com.yhoh.malhaevoca

import com.yhoh.malhaevoca.learn.Area
import com.yhoh.malhaevoca.learn.ArrangeQuestion
import com.yhoh.malhaevoca.learn.AreaScore
import com.yhoh.malhaevoca.learn.ChoiceQuestion
import com.yhoh.malhaevoca.learn.CourseBuilder
import com.yhoh.malhaevoca.learn.CourseSession
import com.yhoh.malhaevoca.learn.Difficulty
import com.yhoh.malhaevoca.learn.DueItem
import com.yhoh.malhaevoca.learn.GrammarCard
import com.yhoh.malhaevoca.learn.ItemKind
import com.yhoh.malhaevoca.learn.Question
import com.yhoh.malhaevoca.learn.QuestionType
import com.yhoh.malhaevoca.learn.Section
import com.yhoh.malhaevoca.learn.SpeakClozeQuestion
import com.yhoh.malhaevoca.learn.SpeakMode
import com.yhoh.malhaevoca.learn.SpeakSentenceQuestion
import com.yhoh.malhaevoca.learn.SpeechGrader
import com.yhoh.malhaevoca.learn.StudyStats
import com.yhoh.malhaevoca.learn.TextMatch
import com.yhoh.malhaevoca.learn.WordCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

class CourseTest {
    private val c = TestData.level1
    private fun builder(seed: Int = 1) = CourseBuilder(c, Random(seed))

    @Test
    fun `하루 코스는 복습, 새 단어, 문법, 듣기 순서로 모든 영역을 담는다`() {
        val due = listOf(DueItem(c.lesson(1)!!.words[0].id, ItemKind.WORD), DueItem("u01-g1", ItemKind.SENTENCE))
        val steps = builder().build(c.lesson(2)!!, due)
        val sections = steps.map { it.section }.distinct()
        assertEquals(listOf(Section.REVIEW, Section.WORDS, Section.GRAMMAR, Section.LISTENING, Section.SPEAKING), sections)
        assertEquals(10, steps.count { it is WordCard })
        assertEquals(1, steps.count { it is GrammarCard })
        val areas = steps.filterIsInstance<Question>().map { it.area }.toSet()
        assertTrue(areas.containsAll(Area.entries))
    }

    @Test
    fun `모든 유닛의 모든 문제는 정답이 보기 안에 있다`() {
        for (seed in 1..5) for (lesson in c.lessons) {
            builder(seed).build(lesson, emptyList()).filterIsInstance<Question>().forEach { q ->
                when (q) {
                    is ChoiceQuestion -> {
                        assertTrue(q.options.size >= 2)
                        assertTrue(q.answerIndex in q.options.indices)
                        assertEquals("보기가 겹침: ${q.options}", q.options.size, q.options.map { it.lowercase() }.toSet().size)
                        assertTrue(q.isCorrect(q.answerIndex))
                    }
                    is ArrangeQuestion -> {
                        val words = TextMatch.cards(q.sentence.en)
                        val rest = words.drop(q.prefilled.size)
                        assertEquals(words.take(q.prefilled.size), q.prefilled)
                        assertTrue(q.isCorrect(rest))
                        assertEquals(rest.size, q.needed)
                        // 정답 카드는 모두 있고, 나머지는 문장에 없는 방해 카드
                        val left = q.cards.toMutableList()
                        rest.forEach { assertTrue("카드 없음: $it", left.remove(it)) }
                        assertEquals(q.distractors, left.size)
                        left.forEach { d -> assertTrue(words.none { it.equals(d, ignoreCase = true) }) }
                    }
                    is SpeakSentenceQuestion -> {
                        // 정답 문장을 그대로 말하면 100점
                        assertEquals(100, SpeechGrader.gradeSentence(q.sentence.en, listOf(q.sentence.en)).score)
                        if (q.mode == SpeakMode.ROLEPLAY) {
                            assertEquals("B", lesson.dialogue[q.context.size].speaker)
                            assertTrue(q.context.isNotEmpty())
                        }
                    }
                    is SpeakClozeQuestion -> {
                        assertTrue(q.prompt.contains("_____"))
                        // 예문을 그대로 말하면 정답
                        assertTrue(SpeechGrader.gradeCloze(q.sentence.en, q.answer, listOf(q.sentence.en)).correct)
                    }
                }
            }
        }
    }

    @Test
    fun `구간마다 쉬움 보통 어려움이 골고루 있고 쉬운 문제부터 낸다`() {
        val due = c.lesson(1)!!.words.map { DueItem(it.id, ItemKind.WORD) } +
            (0 until 3).map { DueItem(c.lesson(1)!!.grammarSentenceId(it), ItemKind.SENTENCE) }
        for (seed in 1..5) for (lesson in c.lessons.drop(1)) {
            val steps = builder(seed).build(lesson, due)
            for (section in Section.entries) {
                val levels = steps.filter { it.section == section }.filterIsInstance<Question>().map { it.difficulty }
                assertEquals("$section 순서: $levels", levels.sorted(), levels)
                assertEquals("$section 난이도: $levels", Difficulty.entries.toSet(), levels.toSet())
            }
        }
    }

    @Test
    fun `난이도를 고르게 나눈다`() {
        val ten = Difficulty.spread(10)
        assertEquals(10, ten.size)
        assertEquals(listOf(4, 3, 3), Difficulty.entries.map { d -> ten.count { it == d } })
        assertEquals(listOf(Difficulty.EASY), Difficulty.spread(1))
        assertTrue(Difficulty.spread(0).isEmpty())
    }

    @Test
    fun `쉬운 빈칸은 첫 글자 힌트, 어려운 빈칸은 뜻을 숨긴다`() {
        val w = c.allWords.first { it.en == "child" }
        val easy = builder().speakCloze(w, Section.WORDS, Difficulty.EASY)
        assertEquals("c_______", easy.blankLabel)
        assertTrue(easy.showMeaning)
        val hard = builder().speakCloze(w, Section.WORDS, Difficulty.HARD)
        assertEquals("_____", hard.blankLabel)
        assertTrue(hard.hideTranslation)
        val getUp = c.allWords.firstOrNull { it.form == "get up" }
        if (getUp != null) assertEquals("g__ u_", builder().speakCloze(getUp, Section.WORDS, Difficulty.EASY).blankLabel)
    }

    @Test
    fun `쉬운 듣고 고르기는 보기 2개, 보통과 어려움은 4개`() {
        val s = c.lesson(1)!!.words[0].sentence
        assertEquals(2, builder().listenSentence(null, s, Section.LISTENING, Difficulty.EASY).options.size)
        assertEquals(4, builder().listenSentence(null, s, Section.LISTENING, Difficulty.NORMAL).options.size)
        assertEquals(4, builder().listenSentence(null, s, Section.LISTENING, Difficulty.HARD).options.size)
    }

    @Test
    fun `빈칸 말하기 문제는 단어가 빠진 문장을 보여 준다`() {
        val w = c.allWords.first { it.en == "child" }
        val q = builder().speakCloze(w, Section.WORDS)
        assertFalse(q.prompt.contains("children"))
        assertEquals("children", q.answer)
        assertEquals(QuestionType.SPEAK_CLOZE, q.type)
    }

    @Test
    fun `단어 퀴즈는 객관식으로 내지 않는다`() {
        val due = c.lesson(1)!!.words.map { DueItem(it.id, ItemKind.WORD) }
        for (weak in listOf(null, Area.WORD, Area.LISTENING, Area.GRAMMAR)) {
            val steps = builder().build(c.lesson(2)!!, due, weak)
            val wordChoices = steps.filterIsInstance<ChoiceQuestion>().filter { it.itemKind == ItemKind.WORD }
            assertTrue("객관식 단어 문제: $wordChoices", wordChoices.isEmpty())
        }
        val wordQs = builder().build(c.lesson(2)!!, emptyList()).filter { it.section == Section.WORDS && it is Question }
        assertEquals(10, wordQs.size)
        assertTrue(wordQs.all { it is SpeakClozeQuestion })
    }

    @Test
    fun `단어 하나만 틀린 문법 문제는 틀린 단어 고르기`() {
        val b = builder()
        val find = b.fixQuestion(c.lesson(3)!!.grammar.fixes[0]) // You is kind.
        assertEquals(QuestionType.FIND_ERROR, find.type)
        assertEquals("is", find.options[find.answerIndex])
        val choose = b.fixQuestion(c.lesson(5)!!.grammar.fixes[1]) // You are okay?
        assertEquals(QuestionType.CHOOSE_CORRECT, choose.type)
        assertEquals("Are you okay?", choose.options[choose.answerIndex])
    }

    @Test
    fun `틀린 문제는 코스 끝에 한 번만 다시 내고 정답률은 첫 답만 센다`() {
        val steps = builder().build(c.lesson(1)!!, emptyList())
        val s = CourseSession(steps)
        val total = s.total
        var firstWrongDone = false
        while (!s.finished) {
            if (s.current is Question) {
                if (!firstWrongDone) {
                    s.answer(false); firstWrongDone = true
                } else s.answer(true)
            }
            s.next()
        }
        assertEquals(total + 1, s.total)
        val questions = steps.count { it is Question }
        assertEquals(questions, s.areaScores.values.sumOf { it.total })
        assertEquals(questions - 1, s.areaScores.values.sumOf { it.correct })
    }

    @Test
    fun `연속 학습일`() {
        val today = LocalDate.of(2026, 12, 15)
        val days = listOf(today, today.minusDays(1), today.minusDays(2), today.minusDays(4))
        assertEquals(3, StudyStats.streak(days, today))
        assertEquals(2, StudyStats.streak(listOf(today.minusDays(1), today.minusDays(2)), today))
        assertEquals(0, StudyStats.streak(listOf(today.minusDays(3)), today))
    }

    @Test
    fun `정답률이 낮은 영역 찾기`() {
        val scores = mapOf(
            Area.WORD to AreaScore(9, 10),
            Area.LISTENING to AreaScore(3, 6),
            Area.GRAMMAR to AreaScore(0, 2), // 문제가 적으면 보지 않는다
        )
        assertEquals(Area.LISTENING, StudyStats.weakArea(scores))
        assertNull(StudyStats.weakArea(mapOf(Area.WORD to AreaScore(8, 10))))
    }

    @Test
    fun `말하기 구간은 따라 말하기, 영어로 말하기, 대화 B 역할을 담는다`() {
        val lesson = c.lesson(1)!!
        val speaking = builder().build(lesson, emptyList()).filterIsInstance<SpeakSentenceQuestion>()
            .filter { it.section == Section.SPEAKING }
        assertEquals(setOf(SpeakMode.REPEAT, SpeakMode.TRANSLATE, SpeakMode.ROLEPLAY), speaking.map { it.mode }.toSet())
        val roleplay = speaking.filter { it.mode == SpeakMode.ROLEPLAY }
        assertEquals(lesson.dialogue.drop(1).count { it.speaker == "B" }, roleplay.size)
        assertTrue(speaking.all { it.area == Area.SPEAKING })
    }

    @Test
    fun `말하기가 약하면 문장 복습을 말하기로 낸다`() {
        val due = (0 until 3).map { DueItem(c.lesson(1)!!.grammarSentenceId(it), ItemKind.SENTENCE) }
        // 약한 영역은 70% 확률로 고르므로 여러 시드를 합쳐 본다 (15문제 중 1/3 이상)
        val speaking = (1..5).sumOf { seed ->
            builder(seed).buildReviewOnly(due, Area.SPEAKING).count { it is SpeakSentenceQuestion }
        }
        assertTrue("말하기 복습 $speaking", speaking >= 5)
    }
}
