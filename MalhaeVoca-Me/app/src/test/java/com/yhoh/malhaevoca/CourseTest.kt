package com.yhoh.malhaevoca

import com.yhoh.malhaevoca.learn.Area
import com.yhoh.malhaevoca.learn.ArrangeQuestion
import com.yhoh.malhaevoca.learn.AreaScore
import com.yhoh.malhaevoca.learn.ChoiceQuestion
import com.yhoh.malhaevoca.learn.CourseBuilder
import com.yhoh.malhaevoca.learn.CourseSession
import com.yhoh.malhaevoca.learn.DueItem
import com.yhoh.malhaevoca.learn.GrammarCard
import com.yhoh.malhaevoca.learn.ItemKind
import com.yhoh.malhaevoca.learn.Question
import com.yhoh.malhaevoca.learn.QuestionType
import com.yhoh.malhaevoca.learn.Section
import com.yhoh.malhaevoca.learn.SpeakClozeQuestion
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
        assertEquals(listOf(Section.REVIEW, Section.WORDS, Section.GRAMMAR, Section.LISTENING), sections)
        assertEquals(10, steps.count { it is WordCard })
        assertEquals(1, steps.count { it is GrammarCard })
        val areas = steps.filterIsInstance<Question>().map { it.area }.toSet()
        assertTrue(areas.containsAll(listOf(Area.WORD, Area.GRAMMAR, Area.LISTENING)))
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
                        assertTrue(q.isCorrect(TextMatch.cards(q.sentence.en)))
                        assertEquals(TextMatch.cards(q.sentence.en).sorted(), q.cards.sorted())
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
}
