package com.yhoh.goodnight.recording

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 녹음 서비스와 화면이 함께 보는 현재 상태 */
object RecordingState {
    data class Status(
        val recording: Boolean = false,
        val sessionId: Long? = null,
        val startTime: Long = 0,
        val currentDb: Double = 0.0,
        val baselineDb: Double? = null,
        val eventCount: Int = 0,
        val armed: Boolean = false, // 잠들기 전 대기 시간이 끝났는지
        val micBlocked: Boolean = false, // 다른 앱이 마이크를 가져가 무음만 들어오는 중
        val lastFinishedSessionId: Long? = null, // 방금 끝난 기록 (결과 화면으로 이동용)
    )

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    fun update(block: (Status) -> Status) {
        _status.value = block(_status.value)
    }
}
