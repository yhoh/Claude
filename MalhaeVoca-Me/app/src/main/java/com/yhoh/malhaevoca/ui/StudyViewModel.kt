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
import com.yhoh.malhaevoca.learn.CourseSnapshot
import com.yhoh.malhaevoca.learn.DueItem
import com.yhoh.malhaevoca.learn.Step
import com.yhoh.malhaevoca.reminder.ReminderScheduler
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random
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
data class SettingsState(
    val currentUnit: Int,
    val maxReview: Int,
    val speechRate: Float,
    val reminderEnabled: Boolean,
    val reminderHour: Int,
    val reminderMinute: Int,
)

/**
 * 진행 중인 코스. session은 안에서 바뀌므로 rev를 올려서 화면을 다시 그린다.
 * unit이 null이면 복습만 하는 코스.
 */
data class CourseUi(
    val session: CourseSession,
    val unit: Int?,
    /** 공부 시간 계산 기준 (이어 할 때는 이전에 공부한 시간만큼 앞당긴다) */
    val startedAt: Long,
    /** 이어 하기용 저장 재료 */
    val seed: Long,
    val due: List<DueItem>,
    val weakArea: Area?,
    val rev: Int = 0,
    /** 코스를 마쳤을 때의 결과 */
    val result: Map<Area, AreaScore>? = null,
)

class StudyViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = StudyRepository(app)
    val curriculum = repo.curriculum
    val speaker = Speaker(app)
    val listener = Listener(app)

    val items: StateFlow<List<ReviewItem>> =
        repo.items.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val studyDays: StateFlow<List<StudyDay>> =
        repo.studyDays.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<SettingsState> = _settings

    private val _course = MutableStateFlow<CourseUi?>(null)
    val course: StateFlow<CourseUi?> = _course

    val lastUnit: Int get() = curriculum.lessons.maxOf { it.unit }

    private fun readSettings() = repo.settings.let {
        SettingsState(it.currentUnit, it.maxReview, it.speechRate, it.reminderEnabled, it.reminderHour, it.reminderMinute)
    }

    /** 이어 할 수 있는 코스 (오늘 시작한 것만) */
    private val _resumable = MutableStateFlow(loadTodaySnapshot())
    val resumable: StateFlow<CourseSnapshot?> = _resumable

    private fun loadTodaySnapshot(): CourseSnapshot? {
        val snap = repo.loadSnapshot() ?: return null
        if (snap.date != LocalDate.now().toString()) {
            // 지난날 코스는 버린다 (답한 문제의 복습 기록은 이미 저장돼 있다)
            repo.saveSnapshot(null)
            return null
        }
        return snap
    }

    // ---------- 코스 ----------

    /** 오늘의 코스(현재 유닛) 또는 복습만 하는 코스를 시작한다 */
    fun startCourse(reviewOnly: Boolean) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val due = repo.dueItems(now)
            val weak = repo.weakArea()
            val unit = _settings.value.currentUnit.takeIf { !reviewOnly && curriculum.lesson(it) != null }
            val seed = Random.nextLong()
            val steps = buildSteps(seed, unit, due, weak)
            _course.value = CourseUi(CourseSession(steps), unit, now, seed, due, weak)
            saveSnapshot()
        }
    }

    /** 앱을 닫기 전에 하던 코스를 이어 한다 */
    fun resumeCourse() {
        val snap = _resumable.value ?: return
        val steps = buildSteps(snap.seed, snap.unit, snap.due, snap.weakArea)
        val session = CourseSession.replay(steps, snap.history, snap.pending)
        _course.value = CourseUi(
            session, snap.unit, System.currentTimeMillis() - snap.elapsedMs, snap.seed, snap.due, snap.weakArea,
        )
        if (session.finished) next()
    }

    /** 같은 씨앗이면 언제 만들어도 같은 문제 목록이 나온다 */
    private fun buildSteps(seed: Long, unit: Int?, due: List<DueItem>, weak: Area?): List<Step> {
        val builder = CourseBuilder(curriculum, Random(seed))
        val lesson = unit?.let { curriculum.lesson(it) }
        return if (lesson == null) builder.buildReviewOnly(due, weak) else builder.build(lesson, due, weak)
    }

    private fun saveSnapshot() {
        val ui = _course.value ?: return
        val snap = if (ui.session.finished || ui.result != null) {
            null
        } else {
            CourseSnapshot(
                date = LocalDate.now().toString(),
                seed = ui.seed,
                unit = ui.unit,
                due = ui.due,
                weakArea = ui.weakArea,
                elapsedMs = System.currentTimeMillis() - ui.startedAt,
                history = ui.session.history,
                pending = ui.session.pendingAnswer,
            )
        }
        repo.saveSnapshot(snap)
        _resumable.value = snap
    }

    /** 현재 문제에 답했다 */
    fun answer(correct: Boolean) {
        val ui = _course.value ?: return
        val q = ui.session.current as? Question ?: return
        val answeredBefore = q.itemId?.let { ui.session.alreadyAnswered(it) } ?: false
        ui.session.answer(correct)
        _course.value = ui.copy(rev = ui.rev + 1)
        saveSnapshot()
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
            saveSnapshot()
            return
        }
        val scores = ui.session.areaScores
        _course.value = ui.copy(rev = ui.rev + 1, result = scores)
        repo.saveSnapshot(null)
        _resumable.value = null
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

    /** 코스 화면을 닫는다. 끝내지 않은 코스는 저장돼 있어서 오늘 탭에서 이어 할 수 있다 */
    fun closeCourse() {
        saveSnapshot()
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

    fun setReminder(enabled: Boolean, hour: Int, minute: Int) {
        repo.settings.reminderEnabled = enabled
        repo.settings.reminderHour = hour
        repo.settings.reminderMinute = minute
        _settings.value = readSettings()
        ReminderScheduler.schedule(getApplication())
    }

    // ---------- 백업 ----------

    /** 결과 안내 문구 (화면에 잠깐 보여 준다) */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice
    fun clearNotice() {
        _notice.value = null
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            _notice.value = try {
                val json = repo.exportBackup()
                withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use {
                        it.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("파일을 열 수 없어요")
                }
                "백업 파일을 저장했어요."
            } catch (e: Exception) {
                "백업 저장에 실패했어요: ${e.message}"
            }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            _notice.value = try {
                val json = withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use {
                        it.readBytes().toString(Charsets.UTF_8)
                    } ?: error("파일을 열 수 없어요")
                }
                val data = repo.importBackup(json)
                _settings.value = readSettings()
                _resumable.value = null
                "기록을 가져왔어요. 배운 항목 ${data.items.size}개, 학습한 날 ${data.days.size}일."
            } catch (e: Exception) {
                "가져오기에 실패했어요: ${e.message}"
            }
        }
    }

    override fun onCleared() {
        speaker.shutdown()
        listener.destroy()
    }
}
