package com.yhoh.malhaevoca.data

import android.content.Context
import com.yhoh.malhaevoca.learn.Area
import com.yhoh.malhaevoca.learn.AreaScore
import androidx.room.withTransaction
import com.yhoh.malhaevoca.learn.CourseSnapshot
import com.yhoh.malhaevoca.learn.Curriculum
import com.yhoh.malhaevoca.learn.DueItem
import com.yhoh.malhaevoca.learn.ItemKind
import com.yhoh.malhaevoca.learn.Question
import com.yhoh.malhaevoca.learn.StudyStats
import java.time.LocalDate

/** 학습 자료(assets)와 학습 기록(Room)을 한곳에서 다룬다 */
class StudyRepository(context: Context) {
    private val db = StudyDatabase.get(context)
    private val dao = db.dao()
    val settings = Settings(context.applicationContext)

    val curriculum: Curriculum = context.assets.open("curriculum/level1.json")
        .bufferedReader().use { Curriculum.parse(it.readText()) }

    val items = dao.allItems()
    val studyDays = dao.studyDays()

    suspend fun dueItems(now: Long): List<DueItem> =
        dao.dueItems(now, settings.maxReview).map { DueItem(it.itemId, ItemKind.valueOf(it.kind)) }

    /** 최근 학습일에 정답률이 낮았던 영역 */
    suspend fun weakArea(): Area? = dao.latestDay()?.let { StudyStats.weakArea(it.scores()) }

    /** 답을 기록하고 복습 단계를 갱신한다 */
    suspend fun recordAnswer(q: Question, correct: Boolean, answeredThisCourse: Boolean, now: Long) {
        dao.insertLog(AnswerLog(at = now, itemId = q.itemId, area = q.area.name, type = q.type, correct = correct))
        val id = q.itemId ?: return
        val old = dao.item(id)
        val update = StudyStats.reviewUpdate(old?.stage, answeredThisCourse, correct, now)
        val base = old ?: ReviewItem(itemId = id, kind = q.itemKind.name, stage = 0, dueAt = now)
        dao.upsertItem(
            base.copy(
                stage = update?.stage ?: base.stage,
                dueAt = update?.dueAt ?: base.dueAt,
                correctCount = base.correctCount + if (correct) 1 else 0,
                wrongCount = base.wrongCount + if (correct) 0 else 1,
                lastAnsweredAt = now,
            ),
        )
    }

    /** 코스를 마치면 오늘 기록에 더한다 */
    suspend fun finishCourse(date: LocalDate, seconds: Long, unit: Int?, scores: Map<Area, AreaScore>) {
        val key = date.toString()
        val day = dao.day(key) ?: StudyDay(date = key)
        dao.upsertDay(day.plus(seconds, unit, scores))
    }

    suspend fun setStarred(itemId: String, starred: Boolean) = dao.setStarred(itemId, starred)

    // ---------- 이어 하기 ----------

    fun loadSnapshot(): CourseSnapshot? = settings.courseSnapshot?.let { CourseSnapshot.fromJson(it) }
    fun saveSnapshot(snapshot: CourseSnapshot?) {
        settings.courseSnapshot = snapshot?.toJson()
    }

    // ---------- 백업 ----------

    suspend fun exportBackup(): String =
        BackupData(dao.allItemsOnce(), dao.allDaysOnce(), dao.allLogsOnce(), settings.currentUnit).toJson()

    /** 백업 파일 내용으로 지금 기록을 모두 바꾼다 */
    suspend fun importBackup(json: String): BackupData {
        val data = BackupData.fromJson(json)
        db.withTransaction {
            dao.deleteAllItems()
            dao.deleteAllDays()
            dao.deleteAllLogs()
            dao.insertItems(data.items)
            dao.insertDays(data.days)
            // 기록 id는 새로 매긴다
            dao.insertLogs(data.logs.map { it.copy(id = 0) })
        }
        settings.currentUnit = data.currentUnit
        settings.courseSnapshot = null
        return data
    }
}
