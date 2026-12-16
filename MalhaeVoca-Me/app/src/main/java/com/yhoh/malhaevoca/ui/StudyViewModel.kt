package com.yhoh.malhaevoca.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yhoh.malhaevoca.data.ReviewItem
import com.yhoh.malhaevoca.data.StudyDay
import com.yhoh.malhaevoca.data.StudyRepository
import com.yhoh.malhaevoca.learn.Area
import com.yhoh.malhaevoca.learn.AreaScore
import com.yhoh.malhaevoca.learn.CourseBuilder
import com.yhoh.malhaevoca.learn.CourseSession
import com.yhoh.malhaevoca.learn.Question
import com.yhoh.malhaevoca.speech.Listener
import com.yhoh.malhaevoca.speech.Speaker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** 설정 화면과 오늘 화면에 보여 줄 값 */
data class SettingsState(val currentUnit: Int, val maxReview: Int, val speechRate: Float)

/**
 * 진행 중인 코스. session은 안에서 바뀌므로 rev를 올려서 화면을 다시 그린다.
 * unit이 null이면 복습만 하는 코스.
 */
data class CourseUi(
    val session: CourseSession,
    val unit: Int?,
    val startedAt: Long,
    val rev: Int = 0,
    /** 코스를 마쳤을 때의 결과 */
    val result: Map<Area, AreaScore>? = null,
)

class StudyViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = StudyRepository(app)
    val curriculum = repo.curriculum
    val speaker = Speaker(app)
    val listener = Listener(app)
    private val builder = CourseBuilder(curriculum)

    val items: StateFlow<List<ReviewItem>> =
        repo.items.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val studyDays: StateFlow<List<StudyDay>> =
        repo.studyDays.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<SettingsState> = _settings

    private val _course = MutableStateFlow<CourseUi?>(null)
    val course: StateFlow<CourseUi?> = _course

    val lastUnit: Int get() = curriculum.lessons.maxOf { it.unit }

    private fun readSettings() = repo.settings.let { SettingsState(it.currentUnit, it.maxReview, it.speechRate) }

    // ---------- 코스 ----------

    /** 오늘의 코스(현재 유닛) 또는 복습만 하는 코스를 시작한다 */
    fun startCourse(reviewOnly: Boolean) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val due = repo.dueItems(now)
            val weak = repo.weakArea()
            val unit = _settings.value.currentUnit
            val lesson = curriculum.lesson(unit)
            val steps = if (reviewOnly || lesson == null) builder.buildReviewOnly(due, weak) else builder.build(lesson, due, weak)
            _course.value = CourseUi(CourseSession(steps), if (reviewOnly || lesson == null) null else unit, now)
        }
    }

    /** 현재 문제에 답했다 */
    fun answer(correct: Boolean) {
        val ui = _course.value ?: return
        val q = ui.session.current as? Question ?: return
        val answeredBefore = q.itemId?.let { ui.session.alreadyAnswered(it) } ?: false
        ui.session.answer(correct)
        _course.value = ui.copy(rev = ui.rev + 1)
        viewModelScope.launch {
            repo.recordAnswer(q, correct, answeredBefore, System.currentTimeMillis())
        }
    }

    /** 다음 화면으로. 마지막이면 결과를 저장하고 진도를 올린다 */
    fun next() {
        val ui = _course.value ?: return
        ui.session.next()
        if (!ui.session.finished) {
            _course.value = ui.copy(rev = ui.rev + 1)
            return
        }
        val scores = ui.session.areaScores
        _course.value = ui.copy(rev = ui.rev + 1, result = scores)
        viewModelScope.launch {
            val seconds = (System.currentTimeMillis() - ui.startedAt) / 1000
            repo.finishCourse(LocalDate.now(), seconds, ui.unit, scores)
            val unit = ui.unit
            if (unit != null && unit == repo.settings.currentUnit && unit < lastUnit) {
                repo.settings.currentUnit = unit + 1
                _settings.value = readSettings()
            }
        }
    }

    fun closeCourse() {
        speaker.stop()
        listener.reset()
        _course.value = null
    }

    // ---------- 듣기 ----------

    fun speak(text: String) = speaker.speak(text, _settings.value.speechRate)

    // ---------- 말하기 ----------

    /** 음성 인식 시작. 읽어 주던 소리가 마이크에 들어가지 않게 먼저 멈춘다 */
    fun startListening() {
        speaker.stop()
        listener.start()
    }

    // ---------- 단어장 ----------

    fun setStarred(itemId: String, starred: Boolean) {
        viewModelScope.launch { repo.setStarred(itemId, starred) }
    }

    // ---------- 설정 ----------

    fun setCurrentUnit(unit: Int) {
        repo.settings.currentUnit = unit.coerceIn(1, lastUnit)
        _settings.value = readSettings()
    }

    fun setMaxReview(count: Int) {
        repo.settings.maxReview = count
        _settings.value = readSettings()
    }

    fun setSpeechRate(rate: Float) {
        repo.settings.speechRate = rate
        _settings.value = readSettings()
    }

    override fun onCleared() {
        speaker.shutdown()
        listener.destroy()
    }
}
