package com.yhoh.workout.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yhoh.workout.data.ExerciseCatalog
import com.yhoh.workout.data.ExerciseSummary
import com.yhoh.workout.data.ReminderConfig
import com.yhoh.workout.data.ReminderSettings
import com.yhoh.workout.data.RoutineItem
import com.yhoh.workout.data.RoutineProgress
import com.yhoh.workout.data.SetRecord
import androidx.room.withTransaction
import com.yhoh.workout.data.WorkoutDatabase
import com.yhoh.workout.data.allExercisesFor
import com.yhoh.workout.data.copyRoutine
import com.yhoh.workout.data.routineProgress
import com.yhoh.workout.data.suggestedAmount
import com.yhoh.workout.data.summarizeDay
import com.yhoh.workout.reminder.ReminderScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

// 화면과 데이터베이스 사이를 잇는다. 오늘 기록, 주간 루틴, 알림 설정을 다룬다.
class WorkoutViewModel(application: Application) : AndroidViewModel(application) {
    private val db = WorkoutDatabase.get(application)
    private val setDao = db.setRecordDao()
    private val routineDao = db.routineDao()
    private val reminderSettings = ReminderSettings(application)

    // 앱을 켠 날짜 기준 (자정을 넘겨 켜 두면 다시 열 때 갱신된다)
    val today: LocalDate = LocalDate.now()

    private val todaySummaryFlow = setDao.observeDay(today.toEpochDay()).map { summarizeDay(it) }

    val todaySummaries: StateFlow<List<ExerciseSummary>> =
        todaySummaryFlow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // 모든 세트 기록 (달력, 진척 그래프용)
    val allRecords: StateFlow<List<SetRecord>> =
        setDao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // 요일(1~7)별 루틴 항목
    val routineByDay: StateFlow<Map<Int, List<RoutineItem>>> =
        routineDao.observeAll()
            .map { items -> items.groupBy { it.dayOfWeek } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    // 오늘 루틴과 진행 상황
    val todayRoutine: StateFlow<List<RoutineProgress>> =
        combine(routineDao.observeAll(), todaySummaryFlow) { items, summaries ->
            routineProgress(items.filter { it.dayOfWeek == today.dayOfWeek.value }, summaries)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _reminder = MutableStateFlow(reminderSettings.load())
    val reminder: StateFlow<ReminderConfig> = _reminder.asStateFlow()

    init {
        // 앱을 열 때마다 알람 예약을 확인한다 (예약이 사라졌을 때를 대비).
        ReminderScheduler.schedule(application, _reminder.value)
    }

    fun addSet(exerciseId: String, amount: Int) {
        if (amount <= 0) return
        viewModelScope.launch {
            setDao.insert(
                SetRecord(
                    exerciseId = exerciseId,
                    epochDay = today.toEpochDay(),
                    amount = amount,
                    createdAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun deleteSet(id: Long) {
        viewModelScope.launch { setDao.delete(id) }
    }

    // 루틴에 운동을 추가한다. 기본 목표는 3세트 × 기본값(10회 또는 30초)
    fun addRoutineItem(dayOfWeek: Int, exerciseId: String) {
        val exercise = ExerciseCatalog.find(exerciseId) ?: return
        viewModelScope.launch {
            routineDao.insert(
                RoutineItem(
                    dayOfWeek = dayOfWeek,
                    exerciseId = exerciseId,
                    targetSets = 3,
                    targetAmount = suggestedAmount(exercise.measure, null),
                    position = routineDao.nextPosition(dayOfWeek),
                ),
            )
        }
    }

    // 고른 요일에 아직 없는 운동을 모두 기본 목표로 추가한다.
    fun addAllExercises(dayOfWeek: Int) {
        viewModelScope.launch {
            val items = allExercisesFor(dayOfWeek, routineDao.getDay(dayOfWeek))
            if (items.isNotEmpty()) routineDao.insertAll(items)
        }
    }

    // 고른 요일의 루틴을 나머지 6개 요일에 똑같이 넣는다. 다른 요일의 기존 루틴은 지운다.
    fun applyToWholeWeek(dayOfWeek: Int) {
        viewModelScope.launch {
            db.withTransaction {
                val source = routineDao.getDay(dayOfWeek)
                val others = (1..7).filter { it != dayOfWeek }
                others.forEach { routineDao.deleteDay(it) }
                routineDao.insertAll(copyRoutine(source, others))
            }
        }
    }

    fun updateRoutineItem(item: RoutineItem) {
        if (item.targetSets < 1 || item.targetAmount < 1) return
        viewModelScope.launch { routineDao.update(item) }
    }

    fun deleteRoutineItem(id: Long) {
        viewModelScope.launch { routineDao.delete(id) }
    }

    fun setReminder(config: ReminderConfig) {
        _reminder.value = config
        reminderSettings.save(config)
        ReminderScheduler.schedule(getApplication(), config)
    }
}
