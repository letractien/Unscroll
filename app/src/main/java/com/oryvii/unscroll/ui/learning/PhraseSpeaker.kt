package com.oryvii.unscroll.ui.learning

import android.content.Context
import android.speech.tts.TextToSpeech
import com.oryvii.unscroll.data.learning.StudyLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class SpeakResult { SPOKEN, ENGINE_STARTING, ENGINE_UNAVAILABLE, VOICE_MISSING }

enum class SpeakerState { IDLE, STARTING, READY, FAILED }

/**
 * Đọc câu bằng giọng có sẵn trên máy. Engine chỉ được khởi tạo khi gọi [start] (khởi tạo TTS tốn
 * thời gian và bộ nhớ) và được giải phóng bằng [shutdown]. Mỗi lần đọc kiểm tra máy có giọng của
 * ngôn ngữ đó không: giọng tiếng Trung phồn thể thường chưa được cài sẵn.
 *
 * Mọi hàm gọi từ luồng chính.
 */
class PhraseSpeaker(context: Context) {
    private val appContext = context.applicationContext
    private var engine: TextToSpeech? = null

    // Callback khởi tạo của một engine đã bị shutdown không được ghi đè trạng thái của engine mới.
    private var generation = 0
    private val _state = MutableStateFlow(SpeakerState.IDLE)
    val state: StateFlow<SpeakerState> = _state

    fun start() {
        if (engine != null) return
        val mine = ++generation
        _state.value = SpeakerState.STARTING
        engine = try {
            TextToSpeech(appContext) { status ->
                if (mine == generation) {
                    _state.value = if (status == TextToSpeech.SUCCESS) SpeakerState.READY else SpeakerState.FAILED
                }
            }
        } catch (error: RuntimeException) {
            // Some devices throw while binding to a broken or disabled engine; treat it as "no speech".
            _state.value = SpeakerState.FAILED
            null
        }
    }

    fun speak(text: String, language: StudyLanguage, slow: Boolean = false): SpeakResult {
        when (_state.value) {
            SpeakerState.IDLE -> {
                start()
                return SpeakResult.ENGINE_STARTING
            }
            SpeakerState.STARTING -> return SpeakResult.ENGINE_STARTING
            SpeakerState.FAILED -> return SpeakResult.ENGINE_UNAVAILABLE
            SpeakerState.READY -> Unit
        }
        val tts = engine ?: return SpeakResult.ENGINE_STARTING
        if (tts.isLanguageAvailable(language.speechLocale) < TextToSpeech.LANG_AVAILABLE) return SpeakResult.VOICE_MISSING
        if (tts.setLanguage(language.speechLocale) < TextToSpeech.LANG_AVAILABLE) return SpeakResult.VOICE_MISSING
        tts.setSpeechRate(if (slow) SLOW_RATE else NORMAL_RATE)
        // ERROR (for example the engine's service died) must not be reported as speech that never comes.
        if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID) == TextToSpeech.ERROR) return SpeakResult.ENGINE_UNAVAILABLE
        return SpeakResult.SPOKEN
    }

    fun stop() {
        engine?.stop()
    }

    /** Giải phóng engine; gọi [start] lại khi cần đọc tiếp. */
    fun shutdown() {
        generation++
        engine?.shutdown()
        engine = null
        _state.value = SpeakerState.IDLE
    }

    private companion object {
        const val NORMAL_RATE = 1.0f
        const val SLOW_RATE = 0.6f
        const val UTTERANCE_ID = "phrase"
    }
}
