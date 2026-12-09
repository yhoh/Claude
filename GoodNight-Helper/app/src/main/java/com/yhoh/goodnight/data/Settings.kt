package com.yhoh.goodnight.data

import android.content.Context

/** 간단한 설정값. 휴대폰 안의 SharedPreferences에 저장한다. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** 잠들기 전 대기 시간(분). 이 시간 동안은 소리 이벤트를 저장하지 않는다. */
    var sleepDelayMinutes: Int
        get() = prefs.getInt(KEY_DELAY, 15)
        set(value) = prefs.edit().putInt(KEY_DELAY, value).apply()

    /** 감지 민감도: 기준 소음보다 몇 dB 커야 이벤트로 볼지. 작을수록 민감 */
    var thresholdDb: Int
        get() = prefs.getInt(KEY_THRESHOLD, 10)
        set(value) = prefs.edit().putInt(KEY_THRESHOLD, value).apply()

    companion object {
        private const val KEY_DELAY = "sleep_delay_minutes"
        private const val KEY_THRESHOLD = "threshold_db"
        val DELAY_CHOICES = listOf(0, 15, 30, 45)
        val THRESHOLD_CHOICES = listOf(6 to "높음", 10 to "보통", 15 to "낮음")
    }
}
