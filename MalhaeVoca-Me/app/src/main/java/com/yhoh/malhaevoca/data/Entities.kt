package com.yhoh.malhaevoca.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.yhoh.malhaevoca.learn.Area
import com.yhoh.malhaevoca.learn.AreaScore

/** 복습 항목 하나 (단어 또는 문장)의 간격 반복 상태 */
@Entity(tableName = "review_items")
data class ReviewItem(
    @PrimaryKey val itemId: String,
    /** WORD 또는 SENTENCE */
    val kind: String,
    val stage: Int,
    val dueAt: Long,
    val correctCount: Int = 0,
    val wrongCount: Int = 0,
    val starred: Boolean = false,
    val lastAnsweredAt: Long = 0,
)

/** 문제 하나에 답한 기록 */
@Entity(tableName = "answer_logs")
data class AnswerLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val itemId: String?,
    val area: String,
    val type: String,
    val correct: Boolean,
)

/** 하루 학습 기록. date는 yyyy-MM-dd */
@Entity(tableName = "study_days")
data class StudyDay(
    @PrimaryKey val date: String,
    val seconds: Long = 0,
    /** 이날 마친 유닛 번호들 (쉼표로 구분) */
    val unitsDone: String = "",
    val wordCorrect: Int = 0,
    val wordTotal: Int = 0,
    val grammarCorrect: Int = 0,
    val grammarTotal: Int = 0,
    val listeningCorrect: Int = 0,
    val listeningTotal: Int = 0,
    val speakingCorrect: Int = 0,
    val speakingTotal: Int = 0,
) {
    fun scores(): Map<Area, AreaScore> = mapOf(
        Area.WORD to AreaScore(wordCorrect, wordTotal),
        Area.GRAMMAR to AreaScore(grammarCorrect, grammarTotal),
        Area.LISTENING to AreaScore(listeningCorrect, listeningTotal),
        Area.SPEAKING to AreaScore(speakingCorrect, speakingTotal),
    )

    /** 이번 코스 결과를 더한 새 기록 */
    fun plus(addSeconds: Long, unit: Int?, add: Map<Area, AreaScore>): StudyDay {
        fun s(a: Area) = add[a] ?: AreaScore()
        val units = unitsDone.split(",").filter { it.isNotBlank() }.toMutableList()
        if (unit != null && unit.toString() !in units) units += unit.toString()
        return copy(
            seconds = seconds + addSeconds,
            unitsDone = units.joinToString(","),
            wordCorrect = wordCorrect + s(Area.WORD).correct,
            wordTotal = wordTotal + s(Area.WORD).total,
            grammarCorrect = grammarCorrect + s(Area.GRAMMAR).correct,
            grammarTotal = grammarTotal + s(Area.GRAMMAR).total,
            listeningCorrect = listeningCorrect + s(Area.LISTENING).correct,
            listeningTotal = listeningTotal + s(Area.LISTENING).total,
            speakingCorrect = speakingCorrect + s(Area.SPEAKING).correct,
            speakingTotal = speakingTotal + s(Area.SPEAKING).total,
        )
    }
}
