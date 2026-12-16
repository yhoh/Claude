package com.yhoh.malhaevoca

import com.yhoh.malhaevoca.learn.SpeechGrader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechGraderTest {
    @Test
    fun `문장 전체를 말하고 빈칸 단어가 맞으면 정답`() {
        val r = SpeechGrader.gradeCloze("This is my mother.", "mother", listOf("this is my mother"))
        assertTrue(r.correct)
        assertEquals(100, r.sentenceScore)
        assertEquals("mother", r.blankHeard)
    }

    @Test
    fun `빈칸 자리에 다른 단어를 말하면 오답이고 무엇이 들렸는지 알려 준다`() {
        val r = SpeechGrader.gradeCloze("This is my mother.", "mother", listOf("this is my father"))
        assertFalse(r.correct)
        assertFalse(r.tooShort)
        assertEquals("father", r.blankHeard)
        assertEquals(listOf(true, true, true, false), r.matched)
    }

    @Test
    fun `빈칸 단어만 말하면 문장 전체를 다시 말하게 한다`() {
        val r = SpeechGrader.gradeCloze("There is a park near my house.", "park", listOf("park"))
        assertTrue(r.blankCorrect)
        assertTrue(r.tooShort)
        assertFalse(r.correct)
    }

    @Test
    fun `인식 후보 중 빈칸이 맞는 것을 고른다`() {
        val r = SpeechGrader.gradeCloze("I am tired.", "tired", listOf("I am tire", "I am tired"))
        assertTrue(r.correct)
        assertEquals("I am tired", r.heard)
    }

    @Test
    fun `줄임말, 숫자, 철자 차이는 같게 본다`() {
        assertTrue(SpeechGrader.gradeCloze("I am happy.", "happy", listOf("I'm happy")).correct)
        assertTrue(SpeechGrader.gradeCloze("I am ten years old.", "ten", listOf("I'm 10 years old")).correct)
        assertTrue(SpeechGrader.gradeCloze("Are you okay?", "okay", listOf("are you OK")).correct)
    }

    @Test
    fun `앞뒤에 다른 말이 섞여도 빈칸 자리를 찾는다`() {
        val r = SpeechGrader.gradeCloze("Nice to meet you.", "meet", listOf("uh nice to meet you"))
        assertTrue(r.correct)
        val wrong = SpeechGrader.gradeCloze("Nice to meet you.", "meet", listOf("nice to see you"))
        assertFalse(wrong.correct)
        assertEquals("see", wrong.blankHeard)
    }

    @Test
    fun `직접 입력은 단어 하나 또는 문장 전체`() {
        assertTrue(SpeechGrader.gradeTyped("The children are happy.", "children", " Children ").correct)
        assertFalse(SpeechGrader.gradeTyped("The children are happy.", "children", "childs").correct)
        assertTrue(SpeechGrader.gradeTyped("The children are happy.", "children", "The children are happy").correct)
    }

    @Test
    fun `아무것도 들리지 않으면 오답이 아니라 다시 말하기`() {
        val r = SpeechGrader.gradeCloze("I am tired.", "tired", emptyList())
        assertFalse(r.correct)
        assertTrue(r.tooShort)
    }

    @Test
    fun `들린 말에서 빈칸 정답 단어만 강조한다`() {
        assertEquals(
            listOf("This" to false, "is" to false, "my" to false, "Mother" to true),
            SpeechGrader.highlight("This is my Mother", "mother"),
        )
        // 숫자로 인식돼도 정답 단어로 본다
        assertEquals(listOf("I'm" to false, "10" to true), SpeechGrader.highlight("I'm 10", "ten"))
        assertTrue(SpeechGrader.highlight("", "ten").isEmpty())
    }

    @Test
    fun `문장 말하기는 정답 단어의 80% 이상이 들리면 정답`() {
        val full = SpeechGrader.gradeSentence("There is a park near my house.", listOf("there is a park near my house"))
        assertEquals(100, full.score)
        assertTrue(full.correct)
        // 7단어 중 6단어 (86%)
        assertTrue(SpeechGrader.gradeSentence("There is a park near my house.", listOf("there is park near my house")).correct)
        // 7단어 중 4단어 (57%)
        val half = SpeechGrader.gradeSentence("There is a park near my house.", listOf("there is a bank"))
        assertFalse(half.correct)
        assertEquals(listOf(true, true, true, false, false, false, false), half.matched)
    }

    @Test
    fun `문장 말하기는 후보 중 가장 잘 맞는 것을 쓰고 덧붙인 말은 감점하지 않는다`() {
        val r = SpeechGrader.gradeSentence("I'm fine, thank you.", listOf("I'm find thank you", "um I am fine thank you very much"))
        assertEquals(100, r.score)
        assertEquals("um I am fine thank you very much", r.heard)
        assertTrue(SpeechGrader.gradeSentence("I am fine.", emptyList()).empty)
    }
}
