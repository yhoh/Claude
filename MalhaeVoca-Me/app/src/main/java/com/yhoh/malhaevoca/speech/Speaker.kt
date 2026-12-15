package com.yhoh.malhaevoca.speech

import android.content.Context
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/** 휴대폰에 들어 있는 TTS로 영어(미국) 문장을 읽어 준다. 인터넷 없이 동작한다. */
class Speaker(context: Context) : TextToSpeech.OnInitListener {
    enum class State { LOADING, READY, MISSING_VOICE, ERROR }

    private val _state = MutableStateFlow(State.LOADING)
    val state: StateFlow<State> = _state

    private val tts = TextToSpeech(context.applicationContext, this)

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            _state.value = State.ERROR
            return
        }
        val result = tts.setLanguage(Locale.US)
        _state.value = if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            State.MISSING_VOICE
        } else {
            State.READY
        }
    }

    fun speak(text: String, rate: Float) {
        if (_state.value != State.READY) return
        tts.setSpeechRate(rate)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "malhaevoca")
    }

    fun stop() = tts.stop()

    fun shutdown() = tts.shutdown()
}
