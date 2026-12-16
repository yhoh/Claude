package com.yhoh.malhaevoca.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.yhoh.malhaevoca.MainActivity
import com.yhoh.malhaevoca.data.Settings
import com.yhoh.malhaevoca.data.StudyDatabase
import com.yhoh.malhaevoca.learn.ReminderTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** 매일 정해진 시각에 알람을 한 번 예약한다. 알람이 울리면 다음 날 알람을 다시 예약한다. */
object ReminderScheduler {
    const val ACTION_REMIND = "com.yhoh.malhaevoca.action.REMIND"

    fun schedule(context: Context) {
        val settings = Settings(context.applicationContext)
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = alarmIntent(context)
        alarmManager.cancel(pendingIntent)
        if (!settings.reminderEnabled) return

        val next = ReminderTime.next(LocalDateTime.now(), settings.reminderHour, settings.reminderMinute)
        val millis = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        // 정확한 알람 권한 없이 쓸 수 있는 방식. 절전 중에도 울리지만 몇 분 늦을 수 있다.
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pendingIntent)
    }

    private fun alarmIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_REMIND),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}

/** 알람이 울렸을 때: 오늘 코스를 아직 안 했으면 알림을 띄운다 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ReminderScheduler.ACTION_REMIND) return
        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = StudyDatabase.get(appContext).dao()
                val today = dao.day(LocalDate.now().toString())
                val doneToday = today?.unitsDone?.isNotBlank() == true
                if (!doneToday) {
                    val due = dao.countDue(System.currentTimeMillis())
                    val message = if (due > 0) "오늘의 코스를 시작해 볼까요? 복습할 문제가 ${due}개 있어요." else "오늘의 코스를 시작해 볼까요?"
                    ReminderNotifier.show(appContext, message)
                }
            } finally {
                ReminderScheduler.schedule(appContext)
                pending.finish()
            }
        }
    }
}

/** 휴대폰을 껐다 켜거나 앱을 업데이트하면 예약된 알람이 사라지므로 다시 예약한다 */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> ReminderScheduler.schedule(context)
        }
    }
}

object ReminderNotifier {
    private const val CHANNEL_ID = "study_reminder"
    private const val NOTIFICATION_ID = 1

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "학습 알림", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "오늘의 영어 코스를 아직 안 했으면 알려 줍니다."
            },
        )
    }

    fun show(context: Context, message: String) {
        // 안드로이드 13 이상은 알림 권한이 있어야 한다.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)
        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("영어 공부할 시간이에요")
            .setContentText(message)
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }
}
