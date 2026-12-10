package com.yhoh.goodnight.recording

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.yhoh.goodnight.MainActivity
import com.yhoh.goodnight.audio.AacClipWriter
import com.yhoh.goodnight.audio.BaselineTracker
import com.yhoh.goodnight.audio.EventDetector
import com.yhoh.goodnight.audio.LoudnessMeter
import com.yhoh.goodnight.data.LoudnessSample
import com.yhoh.goodnight.data.Settings
import com.yhoh.goodnight.data.SleepDatabase
import com.yhoh.goodnight.data.SleepSession
import com.yhoh.goodnight.data.SoundEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 밤새 마이크 소리를 듣는 포그라운드 서비스.
 *
 * 1초마다 소리 크기를 재서 그래프용으로 저장하고,
 * 기준 소음보다 큰 소리가 나는 구간만 앞뒤 여유를 붙여 AAC 클립으로 저장한다.
 */
class RecordingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val stopRequested = AtomicBoolean(false)
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopRequested.set(true)
            else -> startRecording()
        }
        return START_NOT_STICKY
    }

    private fun startRecording() {
        if (job?.isActive == true) return
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GoodNight:recording").apply {
            setReferenceCounted(false)
            acquire(12 * 60 * 60 * 1000L) // 최대 12시간
        }

        stopRequested.set(false)
        job = scope.launch {
            try {
                recordLoop()
            } catch (e: Exception) {
                Log.e(TAG, "녹음 중 오류", e)
            } finally {
                wakeLock?.release()
                RecordingState.update { it.copy(recording = false) }
                ServiceCompat.stopForeground(this@RecordingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    @SuppressLint("MissingPermission") // 시작 전에 화면에서 마이크 권한을 받는다
    private suspend fun recordLoop() {
        val dao = SleepDatabase.get(this).dao()
        val settings = Settings(this)
        val armDelayMs = settings.sleepDelayMinutes * 60_000L
        val detector = EventDetector(thresholdDb = settings.thresholdDb.toDouble())
        val baseline = BaselineTracker()

        val startTime = System.currentTimeMillis()
        val sessionId = dao.insertSession(SleepSession(startTime = startTime))
        RecordingState.update {
            RecordingState.Status(recording = true, sessionId = sessionId, startTime = startTime)
        }

        val clipDir = File(filesDir, "clips/$sessionId").apply { mkdirs() }
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer, SAMPLE_RATE * 2) * 2,
        )

        // 이벤트 시작 직전 소리도 클립에 넣기 위해 최근 몇 초를 보관한다
        val preRoll = ArrayDeque<ShortArray>()
        val pendingSamples = ArrayList<LoudnessSample>()
        var writer: AacClipWriter? = null
        var clipFile: File? = null
        var eventCount = 0
        var eventSeconds = 0L
        var second = 0L
        var silencedRun = 0
        var micBlockedShown = false

        suspend fun saveEvent(event: EventDetector.Event) {
            writer?.close()
            writer = null
            val eventStart = startTime + (event.startSecond - PRE_ROLL_SECONDS).coerceAtLeast(0) * 1000
            dao.insertEvent(
                SoundEvent(
                    sessionId = sessionId,
                    startTime = eventStart,
                    durationSeconds = event.durationSeconds + PRE_ROLL_SECONDS,
                    peakDb = event.peakDb,
                    avgDb = event.avgDb,
                    baselineDb = event.baselineDb,
                    clipPath = clipFile?.absolutePath,
                )
            )
            eventCount++
            eventSeconds += event.durationSeconds
            RecordingState.update { it.copy(eventCount = eventCount) }
        }

        recorder.startRecording()
        try {
            while (scope.isActive && !stopRequested.get()) {
                val chunk = ShortArray(SAMPLE_RATE) // 1초 분량
                var filled = 0
                while (filled < chunk.size && !stopRequested.get()) {
                    val n = recorder.read(chunk, filled, chunk.size - filled)
                    if (n < 0) throw IllegalStateException("AudioRecord.read 오류 $n")
                    filled += n
                }
                if (filled < chunk.size) break

                val db = LoudnessMeter.rmsDb(chunk)
                // 완전한 무음(0)은 실제 방 소리가 아니라 다른 앱이 마이크를 가져가
                // 안드로이드가 이 앱에 빈 소리를 주는 상태다. 기준 소음 계산에서 뺀다.
                val silencedNow = LoudnessMeter.isSilenced(db)
                silencedRun = if (silencedNow) silencedRun + 1 else 0
                if (!silencedNow) baseline.add(db)
                val base = baseline.baseline() ?: db
                val now = startTime + second * 1000
                val armed = now - startTime >= armDelayMs && !silencedNow

                val micBlocked = silencedRun >= SILENCE_ALERT_SECONDS
                if (micBlocked != micBlockedShown) {
                    micBlockedShown = micBlocked
                    notifyMicState(micBlocked)
                }

                when (detector.process(second, db, base, armed)) {
                    EventDetector.Action.START -> {
                        clipFile = File(clipDir, "clip_${now}.m4a")
                        writer = AacClipWriter(clipFile!!, SAMPLE_RATE).also { w ->
                            preRoll.forEach { w.write(it) }
                            w.write(chunk)
                        }
                    }
                    EventDetector.Action.CONTINUE -> writer?.write(chunk)
                    EventDetector.Action.END -> {
                        writer?.write(chunk)
                        detector.lastEvent?.let { saveEvent(it) }
                    }
                    EventDetector.Action.NONE -> Unit
                }

                preRoll.addLast(chunk)
                while (preRoll.size > PRE_ROLL_SECONDS) preRoll.removeFirst()

                pendingSamples.add(LoudnessSample(sessionId = sessionId, time = now, db = db.toFloat()))
                if (pendingSamples.size >= 60) {
                    dao.insertSamples(pendingSamples.toList())
                    pendingSamples.clear()
                }
                RecordingState.update {
                    it.copy(currentDb = db, baselineDb = base, armed = armed, micBlocked = micBlocked)
                }
                second++
            }
        } finally {
            recorder.stop()
            recorder.release()
            detector.flush(second - 1)?.let { saveEvent(it) }
            writer?.close()
            if (pendingSamples.isNotEmpty()) dao.insertSamples(pendingSamples)
            val endTime = System.currentTimeMillis()
            dao.updateSession(
                SleepSession(
                    id = sessionId,
                    startTime = startTime,
                    endTime = endTime,
                    eventCount = eventCount,
                    eventSeconds = eventSeconds,
                    baselineDb = dao.averageDb(sessionId),
                )
            )
            RecordingState.update {
                RecordingState.Status(lastFinishedSessionId = sessionId)
            }
        }
    }

    private fun notifyMicState(blocked: Boolean) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(blocked))
    }

    private fun buildNotification(micBlocked: Boolean = false): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "수면 녹음", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(if (micBlocked) "마이크가 다른 앱에 막혀 있어요" else "수면 녹음 중")
            .setContentText(
                if (micBlocked) "다른 앱(삼성 헬스 코골이 감지 등)이 마이크를 쓰는 동안은 소리가 들어오지 않아요."
                else "코골이와 잠꼬대를 듣고 있어요. 아침에 앱을 열어 멈춰 주세요."
            )
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(openApp)
            .build()
    }

    override fun onDestroy() {
        stopRequested.set(true)
        // 녹음 루프가 마무리(파일 닫기, DB 저장)할 시간을 준다
        runBlocking { job?.join() }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "RecordingService"
        const val SAMPLE_RATE = 16_000
        const val PRE_ROLL_SECONDS = 2
        /** 이만큼 연속으로 완전한 무음이면 "마이크 막힘"으로 알린다 */
        const val SILENCE_ALERT_SECONDS = 10
        private const val CHANNEL_ID = "recording"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "com.yhoh.goodnight.STOP"

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, RecordingService::class.java))
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, RecordingService::class.java).setAction(ACTION_STOP)
            )
        }

        /** 앱이 강제로 꺼져서 끝나지 못한 기록을 정리한다 */
        suspend fun closeUnfinished(context: Context) {
            if (RecordingState.status.value.recording) return
            val dao = SleepDatabase.get(context).dao()
            for (s in dao.unfinishedSessions()) {
                val events = dao.events(s.id)
                val samples = dao.samples(s.id)
                val end = samples.lastOrNull()?.time ?: s.startTime
                dao.updateSession(
                    s.copy(
                        endTime = end,
                        eventCount = events.size,
                        eventSeconds = events.sumOf { it.durationSeconds },
                        baselineDb = dao.averageDb(s.id),
                    )
                )
            }
        }
    }
}
