package com.yhoh.malhaevoca.data

import android.content.Context

/** 간단한 설정값과 진도. 휴대폰 안의 SharedPreferences에 저장한다. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** 지금 배울 유닛 번호 (1부터) */
    var currentUnit: Int
        get() = prefs.getInt(KEY_UNIT, 1)
        set(value) = prefs.edit().putInt(KEY_UNIT, value).apply()

    /** 하루 코스에 넣는 복습 문제 최대 수 */
    var maxReview: Int
        get() = prefs.getInt(KEY_MAX_REVIEW, 20)
        set(value) = prefs.edit().putInt(KEY_MAX_REVIEW, value).apply()

    /** 영어 음성 속도 (1.0 = 보통) */
    var speechRate: Float
        get() = prefs.getFloat(KEY_RATE, 1.0f)
        set(value) = prefs.edit().putFloat(KEY_RATE, value).apply()

    companion object {
        private const val KEY_UNIT = "current_unit"
        private const val KEY_MAX_REVIEW = "max_review"
        private const val KEY_RATE = "speech_rate"

        val MAX_REVIEW_CHOICES = listOf(10, 20, 30)
        val SPEECH_RATE_CHOICES = listOf(0.7f to "느리게", 0.85f to "조금 느리게", 1.0f to "보통")
    }
}
