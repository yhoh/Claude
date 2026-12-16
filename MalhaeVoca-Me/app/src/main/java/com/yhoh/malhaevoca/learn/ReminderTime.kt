package com.yhoh.malhaevoca.learn

import java.time.LocalDateTime
import java.time.LocalTime

object ReminderTime {
    /** 다음 알림 시각: 오늘 그 시각이 아직 안 지났으면 오늘, 지났으면 내일 */
    fun next(now: LocalDateTime, hour: Int, minute: Int): LocalDateTime {
        val todayAt = now.toLocalDate().atTime(LocalTime.of(hour, minute))
        return if (todayAt.isAfter(now)) todayAt else todayAt.plusDays(1)
    }

    /** 예: 7, 5 → "오전 7:05", 20, 30 → "오후 8:30" */
    fun format(hour: Int, minute: Int): String {
        val amPm = if (hour < 12) "오전" else "오후"
        val h = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        return "%s %d:%02d".format(amPm, h, minute)
    }
}
