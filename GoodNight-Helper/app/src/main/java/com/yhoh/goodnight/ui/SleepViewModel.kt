package com.yhoh.goodnight.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yhoh.goodnight.data.NightSummary
import com.yhoh.goodnight.data.Settings
import com.yhoh.goodnight.data.SleepDatabase
import com.yhoh.goodnight.data.SleepSession
import com.yhoh.goodnight.data.SoundEvent
import com.yhoh.goodnight.recording.RecordingService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class SleepViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = SleepDatabase.get(app).dao()
    val settings = Settings(app)

    val sessions: StateFlow<List<SleepSession>> = dao.observeFinishedSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _delayMinutes = MutableStateFlow(settings.sleepDelayMinutes)
    val delayMinutes = _delayMinutes.asStateFlow()
    private val _thresholdDb = MutableStateFlow(settings.thresholdDb)
    val thresholdDb = _thresholdDb.asStateFlow()

    init {
        viewModelScope.launch { RecordingService.closeUnfinished(app) }
    }

    fun setDelay(minutes: Int) {
        settings.sleepDelayMinutes = minutes
        _delayMinutes.value = minutes
    }

    fun setThreshold(db: Int) {
        settings.thresholdDb = db
        _thresholdDb.value = db
    }

    fun session(id: Long): Flow<SleepSession?> = dao.observeSession(id)
    fun events(id: Long): Flow<List<SoundEvent>> = dao.observeEvents(id)

    /** 그래프용 1분 묶음 */
    suspend fun minuteBins(session: SleepSession, events: List<SoundEvent>): List<NightSummary.MinuteBin> =
        NightSummary.minuteBins(
            startTime = session.startTime,
            samples = dao.samples(session.id).map { it.time to it.db.toDouble() },
            events = events.map { it.startTime to it.durationSeconds },
        )

    fun toggleStar(event: SoundEvent) {
        viewModelScope.launch { dao.setStarred(event.id, !event.starred) }
    }

    fun deleteSession(id: Long) {
        viewModelScope.launch {
            dao.deleteSession(id)
            File(getApplication<Application>().filesDir, "clips/$id").deleteRecursively()
        }
    }
}
