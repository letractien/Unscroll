package com.oryvii.unscroll.ui.learning

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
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

    // Key ([keyOf]) of the sentence being read right now, null when silent. Drives the play / stop icon.
    private val _speaking = MutableStateFlow<String?>(null)
    val speaking: StateFlow<String?> = _speaking

    // Utterance ids are unique per call, so a flushed (replaced) utterance cannot clear the new one's state.
    private var utteranceCounter = 0
    @Volatile
    private var activeUtterance: String? = null

    // Where the reading is, as a character offset in the full sentence: [base] is where the current utterance
    // began (it is not 0 after a resume) and [position] the start of the word last reported by the engine.
    private var base = 0
    @Volatile
    private var position = 0

    // A sentence paused by the play / pause button, and the offset to carry on from.
    private var pausedKey: String? = null
    private var pausedAt = 0

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit
        override fun onDone(utteranceId: String?) = finished(utteranceId)

        // Not every engine reports ranges; without them a resume simply starts again from [base].
        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            if (utteranceId != null && utteranceId == activeUtterance) position = base + start
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = finished(utteranceId)
        override fun onError(utteranceId: String?, errorCode: Int) = finished(utteranceId)
        override fun onStop(utteranceId: String?, interrupted: Boolean) = finished(utteranceId)
    }

    private fun finished(utteranceId: String?) {
        if (utteranceId != null && utteranceId == activeUtterance) {
            activeUtterance = null
            _speaking.value = null
        }
    }

    fun start() {
        if (engine != null) return
        val mine = ++generation
        _state.value = SpeakerState.STARTING
        engine = try {
            TextToSpeech(appContext) { status ->
                if (mine == generation) {
                    if (status == TextToSpeech.SUCCESS) engine?.setOnUtteranceProgressListener(progressListener)
                    _state.value = if (status == TextToSpeech.SUCCESS) SpeakerState.READY else SpeakerState.FAILED
                }
            }
        } catch (error: RuntimeException) {
            // Some devices throw while binding to a broken or disabled engine; treat it as "no speech".
            _state.value = SpeakerState.FAILED
            null
        }
    }

    /**
     * Play / pause button. While this sentence is being read it pauses; pressed again it carries on from the
     * word where it stopped instead of starting over. Any other sentence is read from its beginning.
     */
    fun toggle(text: String, language: StudyLanguage): SpeakResult {
        val key = keyOf(text, language)
        if (_speaking.value == key) {
            val at = position
            stop()
            pausedKey = key
            pausedAt = at
            return SpeakResult.SPOKEN
        }
        val from = if (pausedKey == key && pausedAt in 1 until text.length) pausedAt else 0
        return speak(text, language, from = from)
    }

    fun speak(text: String, language: StudyLanguage, slow: Boolean = false, from: Int = 0): SpeakResult {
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
        val utterance = "phrase-${++utteranceCounter}"
        pausedKey = null
        base = from
        position = from
        activeUtterance = utterance
        _speaking.value = keyOf(text, language)
        // ERROR (for example the engine's service died) must not be reported as speech that never comes.
        if (tts.speak(text.substring(from), TextToSpeech.QUEUE_FLUSH, null, utterance) == TextToSpeech.ERROR) {
            activeUtterance = null
            _speaking.value = null
            return SpeakResult.ENGINE_UNAVAILABLE
        }
        return SpeakResult.SPOKEN
    }

    fun stop() {
        activeUtterance = null
        _speaking.value = null
        engine?.stop()
    }

    /** Giải phóng engine; gọi [start] lại khi cần đọc tiếp. */
    fun shutdown() {
        generation++
        activeUtterance = null
        pausedKey = null
        _speaking.value = null
        engine?.shutdown()
        engine = null
        _state.value = SpeakerState.IDLE
    }

    companion object {
        private const val NORMAL_RATE = 1.0f
        private const val SLOW_RATE = 0.6f

        /** Identifies one sentence in one language, to tell which play button is active. */
        fun keyOf(text: String, language: StudyLanguage): String = keyOf(text, language.tag)

        fun keyOf(text: String, languageTag: String): String = "$languageTag|$text"
    }
}
