package com.yhoh.malhaevoca

import com.yhoh.malhaevoca.data.AnswerLog
import com.yhoh.malhaevoca.data.BackupData
import com.yhoh.malhaevoca.data.ReviewItem
import com.yhoh.malhaevoca.data.StudyDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupTest {
    @Test
    fun `백업 파일로 내보냈다가 가져오면 기록이 그대로 (답 기록 번호는 가져올 때 새로 매긴다)`() {
        val data = BackupData(
            items = listOf(ReviewItem("w0001", "WORD", 3, 1_700_000_000_000, 4, 1, true, 1_699_000_000_000)),
            days = listOf(StudyDay(date = "2026-12-16", seconds = 900, unitsDone = "1,2", wordCorrect = 8, wordTotal = 10)),
            logs = listOf(AnswerLog(at = 1L, itemId = null, area = "GRAMMAR", type = "find_error", correct = true)),
            currentUnit = 3,
        )
        assertEquals(data, BackupData.fromJson(data.toJson()))
    }

    @Test
    fun `다른 파일은 가져오지 않는다`() {
        assertThrows(IllegalArgumentException::class.java) { BackupData.fromJson("""{"app":"other"}""") }
        assertThrows(IllegalArgumentException::class.java) { BackupData.fromJson("hello") }
    }
}
