package com.yhoh.malhaevoca

import com.yhoh.malhaevoca.learn.TextMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextMatchTest {
    @Test
    fun `대소문자와 문장부호는 무시하고 비교한다`() {
        assertTrue(TextMatch.sameSentence("Hello, I'm Tom.", "hello i'm tom"))
        assertFalse(TextMatch.sameSentence("I am Tom.", "Am I Tom?"))
    }

    @Test
    fun `단어 카드는 문장부호를 떼고 대소문자는 남긴다`() {
        assertEquals(listOf("Hello", "I'm", "Mina"), TextMatch.cards("Hello, I'm Mina."))
    }

    @Test
    fun `단어 하나만 빈칸으로 바꾼다`() {
        assertEquals("_____ to meet you.", TextMatch.blankOut("Nice to meet you.", "nice"))
        // 다른 단어 안에 들어 있는 글자는 바꾸지 않는다 (cat in "cats"는 다른 단어)
        assertNull(TextMatch.blankOut("I like cats.", "cat"))
        assertEquals("This is _____ orange.", TextMatch.blankOut("This is an orange.", "an"))
    }

    @Test
    fun `틀린 단어 위치 찾기`() {
        assertEquals(1, TextMatch.singleDifference("She is kind.", "She are kind."))
        assertNull(TextMatch.singleDifference("Are you okay?", "You are okay?"))
        assertNull(TextMatch.singleDifference("I am.", "I am not."))
    }
}
