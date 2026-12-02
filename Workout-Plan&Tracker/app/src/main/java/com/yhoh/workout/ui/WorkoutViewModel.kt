package com.yhoh.workout.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yhoh.workout.data.ExerciseSummary
import com.yhoh.workout.data.SetRecord
import com.yhoh.workout.data.WorkoutDatabase
import com.yhoh.workout.data.summarizeDay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

// 화면과 데이터베이스 사이를 잇는다. 오늘 기록을 보여 주고, 세트를 추가·삭제한다.
class WorkoutViewModel(application: Application) : AndroidViewModel(application) {
    private val dao = WorkoutDatabase.get(application).setRecordDao()

    // 앱을 켠 날짜 기준 (자정을 넘겨 켜 두면 다시 열 때 갱신된다)
    val today: LocalDate = LocalDate.now()

    val todaySummaries: StateFlow<List<ExerciseSummary>> =
        dao.observeDay(today.toEpochDay())
            .map { summarizeDay(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addSet(exerciseId: String, amount: Int) {
        if (amount <= 0) return
        viewModelScope.launch {
            dao.insert(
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
        viewModelScope.launch { dao.delete(id) }
    }
}
