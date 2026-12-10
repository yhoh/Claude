package com.yhoh.goodnight.audio

import kotlin.math.log10
import kotlin.math.sqrt

/**
 * 소리 크기 계산.
 *
 * 마이크 원본(16비트 PCM)의 RMS를 데시벨로 바꾼다. 휴대폰마다 마이크 감도가 달라
 * 실제 음압(dB SPL)과 같지는 않으므로, 디지털 최대값 기준 dBFS에 [OFFSET_DB]를 더해
 * 조용한 방이 대략 20~35, 코골이가 45~70 정도로 보이게 맞춘 "상대 dB"를 쓴다.
 */
object LoudnessMeter {
    const val OFFSET_DB = 90.0
    const val MIN_DB = 0.0

    /**
     * 실제 마이크에는 항상 약간의 잡음이 있어서 0이 나오지 않는다.
     * 0이면 다른 앱이 마이크를 쓰는 동안 안드로이드가 빈 소리를 준 것(마이크 막힘)으로 본다.
     */
    fun isSilenced(db: Double): Boolean = db <= MIN_DB

    fun rmsDb(samples: ShortArray, count: Int = samples.size): Double {
        if (count <= 0) return MIN_DB
        var sum = 0.0
        for (i in 0 until count) {
            val v = samples[i].toDouble()
            sum += v * v
        }
        val rms = sqrt(sum / count)
        if (rms < 1.0) return MIN_DB
        val db = 20.0 * log10(rms / 32768.0) + OFFSET_DB
        return db.coerceAtLeast(MIN_DB)
    }
}
