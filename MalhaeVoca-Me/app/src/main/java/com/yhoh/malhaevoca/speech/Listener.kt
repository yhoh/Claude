package com.yhoh.malhaevoca.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 안드로이드 음성 인식(SpeechRecognizer)으로 영어 문장을 듣는다.
 * 메인 스레드에서 만들고 불러야 한다.
 */
class Listener(context: Context) {
    sealed interface State {
        data object Idle : State
        /** 듣는 중. level은 0~1 소리 크기 (마이크가 듣고 있는지 보여 주기용) */
        data class Listening(val level: Float) : State
        /** 인식 결과 후보 (가장 그럴듯한 것부터) */
        data class Done(val candidates: List<String>) : State
        data class Failed(val message: String) : State
    }

    private val appContext = context.applicationContext
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state
    private var recognizer: SpeechRecognizer? = null

    val available: Boolean get() = SpeechRecognizer.isRecognitionAvailable(appContext)

    fun start() {
        if (!available) {
            _state.value = State.Failed("이 휴대폰에서 음성 인식을 쓸 수 없어요. 직접 입력해 주세요.")
            return
        }
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(appContext).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-US")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
        }
        _state.value = State.Listening(0f)
        r.startListening(intent)
    }

    /** 말하기를 끝냈다고 알린다 (결과는 곧 Done으로 온다) */
    fun stop() {
        recognizer?.stopListening()
    }

    fun reset() {
        recognizer?.cancel()
        _state.value = State.Idle
    }

    fun destroy() {
        recognizer?.destroy()
        recognizer = null
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {
            if (_state.value is State.Listening) {
                // 대략 -2 ~ 10 dB 범위를 0~1로
                _state.value = State.Listening(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            }
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}

        override fun onError(error: Int) {
            _state.value = when (error) {
                // 말이 없거나 알아듣지 못함: 빈 결과로 보고 다시 말하게 한다
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> State.Done(emptyList())
                else -> State.Failed(errorMessage(error))
            }
        }

        override fun onResults(results: Bundle?) {
            val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            _state.value = State.Done(list)
        }

        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun errorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "마이크 권한이 필요해요."
        SpeechRecognizer.ERROR_AUDIO -> "마이크를 쓸 수 없어요. 다른 앱(예: 삼성 헬스 코골이 감지)이 마이크를 쓰고 있는지 확인해 주세요."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "인터넷 연결이 필요해요. 와이파이나 데이터를 확인하거나, 영어 오프라인 음성 인식을 설치해 주세요."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "음성 인식이 아직 바빠요. 잠시 뒤 다시 눌러 주세요."
        SpeechRecognizer.ERROR_CLIENT -> "음성 인식이 중단됐어요. 다시 눌러 주세요."
        else -> "음성 인식 오류($error)가 났어요. 다시 해 보거나 직접 입력해 주세요."
    }
}
