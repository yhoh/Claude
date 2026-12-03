package com.yhoh.workout.data

import android.content.Context

data class ReminderConfig(val enabled: Boolean, val hour: Int, val minute: Int)

// 알림 설정은 간단한 값 몇 개라 SharedPreferences에 저장한다.
class ReminderSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("reminder", Context.MODE_PRIVATE)

    fun load(): ReminderConfig = ReminderConfig(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        hour = prefs.getInt(KEY_HOUR, 19),
        minute = prefs.getInt(KEY_MINUTE, 0),
    )

    fun save(config: ReminderConfig) {
        prefs.edit()
            .putBoolean(KEY_ENABLED, config.enabled)
            .putInt(KEY_HOUR, config.hour)
            .putInt(KEY_MINUTE, config.minute)
            .apply()
    }

    private companion object {
        const val KEY_ENABLED = "enabled"
        const val KEY_HOUR = "hour"
        const val KEY_MINUTE = "minute"
    }
}
