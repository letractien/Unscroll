package com.oryvii.unscroll.ui.learning

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.google.gson.stream.JsonReader
import com.oryvii.unscroll.data.learning.StudyLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.lang.ref.SoftReference

enum class SpeakResult { SPOKEN, ENGINE_STARTING, ENGINE_UNAVAILABLE, VOICE_MISSING, PLAYBACK_FAILED }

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
    private var recording: MediaPlayer? = null
    private var recordingKey: String? = null
    // The clip opens in the background: until it is prepared, a second tap on the same button must not touch the player.
    private var recordingReady = false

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
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeStart: (() -> Unit)? = null
    private var activeError: (() -> Unit)? = null

    // Where the reading is, as a character offset in the full sentence: [base] is where the current utterance
    // began (it is not 0 after a resume) and [position] the start of the word last reported by the engine.
    private var base = 0
    @Volatile
    private var position = 0

    // A sentence paused by the play / pause button, and the offset to carry on from.
    private var pausedKey: String? = null
    private var pausedAt = 0

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            mainHandler.post {
                if (utteranceId != null && utteranceId == activeUtterance) {
                    val onStart = activeStart
                    activeStart = null
                    onStart?.invoke()
                }
            }
        }

        override fun onDone(utteranceId: String?) {
            mainHandler.post { finished(utteranceId) }
        }

        // Not every engine reports ranges; without them a resume simply starts again from [base].
        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            if (utteranceId != null && utteranceId == activeUtterance) position = base + start
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = failed(utteranceId)
        override fun onError(utteranceId: String?, errorCode: Int) = failed(utteranceId)
        override fun onStop(utteranceId: String?, interrupted: Boolean) {
            mainHandler.post { finished(utteranceId) }
        }
    }

    private fun finished(utteranceId: String?) {
        if (utteranceId != null && utteranceId == activeUtterance) {
            activeUtterance = null
            activeStart = null
            activeError = null
            _speaking.value = null
        }
    }

    private fun failed(utteranceId: String?) {
        mainHandler.post {
            if (utteranceId != null && utteranceId == activeUtterance) {
                val onError = activeError
                activeError = null
                finished(utteranceId)
                onError?.invoke()
            }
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

    /** True when [text] in [language] is served by the offline audio pack and needs no TTS engine. */
    fun hasRecording(text: String, language: StudyLanguage): Boolean =
        usesBundledAudio(language) && recordingsFor(appContext).containsKey(text)

    /**
     * Play / pause button. While this sentence is being read it pauses; pressed again it carries on from the
     * word where it stopped instead of starting over. Any other sentence is read from its beginning.
     */
    fun toggle(
        text: String,
        language: StudyLanguage,
        onPlaybackStarted: () -> Unit = {},
        onPlaybackError: () -> Unit = {}
    ): SpeakResult {
        val key = keyOf(text, language)
        val clip = if (usesBundledAudio(language)) recordingsFor(appContext)[text] else null
        if (clip != null) return toggleRecording(key, clip, onPlaybackStarted, onPlaybackError)
        if (recording != null) releaseRecording()
        if (_speaking.value == key) {
            val at = position
            stop()
            pausedKey = key
            pausedAt = at
            return SpeakResult.SPOKEN
        }
        val from = if (pausedKey == key && pausedAt in 1 until text.length) pausedAt else 0
        return speak(text, language, from, onPlaybackStarted, onPlaybackError)
    }

    private fun toggleRecording(key: String, clip: Clip, onStarted: () -> Unit, onError: () -> Unit): SpeakResult {
        try {
            val current = recording
            if (current != null && recordingKey == key) {
                if (!recordingReady) return SpeakResult.SPOKEN
                if (current.isPlaying) {
                    current.pause()
                    _speaking.value = null
                } else {
                    current.start()
                    _speaking.value = key
                    onStarted()
                }
                return SpeakResult.SPOKEN
            }
            stop()
            val player = MediaPlayer().also { recording = it }
            player.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build())
            appContext.assets.openFd("$RECORDING_PATH/course.mp3").use {
                player.setDataSource(it.fileDescriptor, it.startOffset + clip.offset, clip.length)
            }
            player.setOnCompletionListener { if (recording === it) releaseRecording() }
            player.setOnErrorListener { failed, _, _ ->
                if (recording === failed) {
                    releaseRecording()
                    onError()
                }
                true
            }
            // prepareAsync: decoding the clip must not hold up the main thread (and the screen) while it opens.
            player.setOnPreparedListener {
                if (recording === it) {
                    try {
                        it.start()
                    } catch (error: IllegalStateException) {
                        releaseRecording()
                        onError()
                        return@setOnPreparedListener
                    }
                    recordingReady = true
                    onStarted()
                }
            }
            recordingKey = key
            _speaking.value = key
            player.prepareAsync()
            return SpeakResult.SPOKEN
        } catch (_: Exception) {
            releaseRecording()
            return SpeakResult.PLAYBACK_FAILED
        }
    }

    private fun releaseRecording() {
        recording?.release()
        recording = null
        recordingKey = null
        recordingReady = false
        _speaking.value = null
    }

    private fun speak(text: String, language: StudyLanguage, from: Int, onStarted: () -> Unit, onError: () -> Unit): SpeakResult {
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
        val locale = language.speechLocale
        if (locale.toLanguageTag() == "zh-TW") {
            val voice = tts.voices.orEmpty().firstOrNull {
                it.locale.language == locale.language && it.locale.country == locale.country &&
                    !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features
            } ?: return SpeakResult.VOICE_MISSING
            if (tts.setVoice(voice) == TextToSpeech.ERROR) return SpeakResult.VOICE_MISSING
        } else if (tts.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) {
            return SpeakResult.VOICE_MISSING
        }
        val utterance = "phrase-${++utteranceCounter}"
        pausedKey = null
        base = from
        position = from
        activeStart = onStarted
        activeError = onError
        activeUtterance = utterance
        _speaking.value = keyOf(text, language)
        // ERROR (for example the engine's service died) must not be reported as speech that never comes.
        if (tts.speak(text.substring(from), TextToSpeech.QUEUE_FLUSH, null, utterance) == TextToSpeech.ERROR) {
            finished(utterance)
            return SpeakResult.ENGINE_UNAVAILABLE
        }
        return SpeakResult.SPOKEN
    }

    fun stop() {
        if (recording != null) releaseRecording()
        activeUtterance = null
        activeStart = null
        activeError = null
        pausedKey = null
        pausedAt = 0
        _speaking.value = null
        engine?.stop()
    }

    /** Giải phóng engine; gọi [start] lại khi cần đọc tiếp. */
    fun shutdown() {
        generation++
        if (recording != null) releaseRecording()
        activeUtterance = null
        activeStart = null
        activeError = null
        pausedKey = null
        _speaking.value = null
        engine?.shutdown()
        engine = null
        _state.value = SpeakerState.IDLE
    }

    private data class Clip(val offset: Long, val length: Long)

    companion object {
        private const val RECORDING_PATH = "learning/speech/zh-TW"
        private const val BUNDLED_SPEECH_TAG = "zh-TW"

        private val recordingsLock = Any()

        @Volatile
        private var recordingsCache = SoftReference<Map<String, Clip>>(null)

        /** Whether this language ships a bundled offline audio pack (so TTS binding can be avoided). */
        fun usesBundledAudio(language: StudyLanguage): Boolean =
            language.speechLocale.toLanguageTag() == BUNDLED_SPEECH_TAG

        /** Preloads the audio index off the main thread so the first Listen tap is instant. */
        suspend fun preloadRecordings(context: Context) {
            if (recordingsCache.get() != null) return
            val app = context.applicationContext
            withContext(Dispatchers.IO) { recordingsFor(app) }
        }

        /** Releases the cached index when the UI goes to the background. */
        fun clearRecordingCache() {
            synchronized(recordingsLock) {
                recordingsCache = SoftReference(null)
            }
        }

        private fun recordingsFor(appContext: Context): Map<String, Clip> {
            recordingsCache.get()?.let { return it }
            return synchronized(recordingsLock) {
                recordingsCache.get()?.let { return@synchronized it }
                val loaded = runCatching {
                    appContext.assets.open("$RECORDING_PATH/index.json").bufferedReader().use { buffered ->
                        JsonReader(buffered).use { reader ->
                            val map = HashMap<String, Clip>(512)
                            reader.beginObject()
                            while (reader.hasNext()) {
                                val text = reader.nextName()
                                reader.beginArray()
                                val offset = reader.nextLong()
                                val length = reader.nextLong()
                                while (reader.hasNext()) reader.skipValue()
                                reader.endArray()
                                map[text] = Clip(offset, length)
                            }
                            reader.endObject()
                            map
                        }
                    }
                }.getOrDefault(emptyMap())
                recordingsCache = SoftReference(loaded)
                loaded
            }
        }

        /** Identifies one sentence in one language, to tell which play button is active. */
        fun keyOf(text: String, language: StudyLanguage): String = keyOf(text, language.tag)

        fun keyOf(text: String, languageTag: String): String = "$languageTag|$text"
    }
}
