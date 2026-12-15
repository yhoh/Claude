package com.yhoh.malhaevoca

import com.yhoh.malhaevoca.learn.TextMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CurriculumTest {
    private val c = TestData.level1

    @Test
    fun `레벨 1은 유닛 1부터 차례대로 있고 유닛마다 단어 10개`() {
        assertEquals(1, c.level)
        assertEquals((1..c.lessons.size).toList(), c.lessons.map { it.unit })
        c.lessons.forEach { assertEquals("유닛 ${it.unit}", 10, it.words.size) }
    }

    @Test
    fun `단어 id는 겹치지 않는다`() {
        val ids = c.lessons.flatMap { l -> l.words.map { it.id } }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `모든 예문에 빈칸으로 만들 단어가 들어 있다`() {
        c.allWords.forEach { w ->
            assertNotNull("${w.en}: ${w.sentence.en}", TextMatch.blankOut(w.sentence.en, w.form))
        }
    }

    @Test
    fun `유닛마다 문법 예문과 대화문이 있다`() {
        c.lessons.forEach {
            assertTrue(it.grammar.examples.isNotEmpty())
            assertTrue(it.grammar.fixes.isNotEmpty())
            assertTrue(it.dialogue.size >= 2)
        }
    }

    @Test
    fun `문법 예문과 대화문을 id로 찾을 수 있다`() {
        val l = c.lesson(3)!!
        assertEquals(l.grammar.examples[0], c.sentence("u03-g1"))
        assertEquals(l.dialogue[1].en, c.sentence("u03-d2")!!.en)
        assertEquals(3, c.unitOfWord(l.words[0].id))
    }

    @Test
    fun `복수형 단어는 예문 속 모양을 쓴다`() {
        val child = c.allWords.first { it.en == "child" }
        assertEquals("children", child.form)
        assertEquals("cat", c.allWords.first { it.en == "cat" }.form)
    }
}
