package com.oryvii.unscroll.ui.learning

import com.oryvii.unscroll.util.launchGuarded
import android.app.Application
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.oryvii.unscroll.data.AppDatabase
import com.oryvii.unscroll.data.learning.BonusSettings
import com.oryvii.unscroll.data.learning.BonusSettingsStore
import com.oryvii.unscroll.data.learning.Category
import com.oryvii.unscroll.data.learning.CustomPhrase
import com.oryvii.unscroll.data.learning.CustomPhraseStore
import com.oryvii.unscroll.data.learning.LearningSource
import com.oryvii.unscroll.data.learning.LearningSettings
import com.oryvii.unscroll.data.learning.LearningSettingsStore
import com.oryvii.unscroll.data.learning.Phrase
import com.oryvii.unscroll.data.learning.PhraseCatalog
import com.oryvii.unscroll.data.learning.PhraseProgress
import com.oryvii.unscroll.data.learning.StudyLanguage
import com.oryvii.unscroll.data.learning.VocabularyReference
import com.oryvii.unscroll.data.learning.startOfStudyDay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/** A sentence the learner saved, in the language they saved it in. */
@Immutable
data class SavedPhrase(val phrase: Phrase, val language: StudyLanguage)

internal enum class TodayCardStatus {
    NEW, REVIEW;

    companion object {
        fun of(phrase: Phrase, row: PhraseProgress, start: Long): TodayCardStatus? = when {
            !phrase.introducesStudyItem -> null
            phrase.introducedSince(row, start) -> NEW
            else -> REVIEW
        }
    }
}

/** A vocabulary or sentence item shown today, with its study status and bookmark state. */
@Immutable
internal data class TodayPhrase(
    val phrase: Phrase,
    val language: StudyLanguage,
    val status: TodayCardStatus,
    val favorite: Boolean
)

/** The languages on offer (from the content registry) and the learner's current choices. */
@Immutable
data class LearningUiState(
    val languages: List<StudyLanguage>,
    val settings: LearningSettings,
    /** Every sentence of the content, for the browsable library. */
    val phrases: List<Phrase> = emptyList(),
    val categories: List<Category> = emptyList(),
    /** The sentences the learner added, oldest first. */
    val custom: List<CustomPhrase> = emptyList(),
    val vocabulary: VocabularyReference? = null,
    val bonusByLanguage: Map<String, BonusSettings> = emptyMap()
)

class LearningViewModel(application: Application) : AndroidViewModel(application) {
    private val store = LearningSettingsStore(application)
    private val bonusStore = BonusSettingsStore(application)
    private val dao = AppDatabase.getDatabase(application).phraseProgressDao()

    private val _state = MutableStateFlow<LearningUiState?>(null)

    /** null until the content registry has been read. */
    val state: StateFlow<LearningUiState?> = _state

    private val _loadFailed = MutableStateFlow(false)

    /** true when the content registry could not be read (corrupt or missing data files). */
    val loadFailed: StateFlow<Boolean> = _loadFailed

    /** Items seen today, newest first. Use a fresh cutoff at midnight even if no progress rows change. */
    @OptIn(ExperimentalCoroutinesApi::class)
    internal val today: StateFlow<List<TodayPhrase>> = flow {
        while (true) {
            val now = System.currentTimeMillis()
            emit(startOfStudyDay(now))
            delay(MINUTE_MS - Math.floorMod(now, MINUTE_MS))
        }
    }
        .distinctUntilChanged()
        .flatMapLatest { start ->
            dao.observeSeenSince(start).map { rows ->
                val catalog = PhraseCatalog.load(application)
                rows.mapNotNull { row ->
                    val phrase = catalog.phrase(row.phraseId) ?: return@mapNotNull null
                    val language = catalog.language(row.language) ?: return@mapNotNull null
                    if (!phrase.supports(language)) return@mapNotNull null
                    val status = TodayCardStatus.of(phrase, row, start) ?: return@mapNotNull null
                    TodayPhrase(phrase, language, status, row.favorite)
                }
            }
        }
        .catch { error ->
            Log.e(TAG, "Could not load cards seen today", error)
            emit(emptyList())
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), emptyList())

    /** The ids of the sentences ever seen, by language tag: the card of the first lessons shows which lesson is open. */
    val seenIds: StateFlow<Map<String, Set<String>>> = dao.observeSeenKeys()
        .map { rows -> rows.groupBy({ it.language }, { it.phraseId }).mapValues { it.value.toSet() } }
        .catch { error ->
            Log.e(TAG, "Could not load the sentences seen", error)
            emit(emptyMap())
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

    /** Saved sentences, newest first. Sentences or languages no longer in the content are skipped. */
    val saved: StateFlow<List<SavedPhrase>> = dao.observeFavorites()
        .map { rows ->
            val catalog = PhraseCatalog.load(application)
            rows.mapNotNull { row ->
                val phrase = catalog.phrase(row.phraseId)
                val language = catalog.language(row.language)
                if (phrase != null && language != null) SavedPhrase(phrase, language) else null
            }
        }
        .catch { error ->
            // The saved list is secondary: a read failure must not take the app down.
            Log.e(TAG, "Could not load saved sentences", error)
            emit(emptyList())
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    init {
        launchGuarded {
            try {
                val catalog = PhraseCatalog.load(application)
                val (settings, bonusByLanguage) = withContext(Dispatchers.IO) {
                    val s = store.read(catalog.languages)
                    val bonus = catalog.languages.associate { it.tag to bonusStore.read(it.tag) }
                    s to bonus
                }
                customStore = CustomPhraseStore(application, catalog.meaningLanguage)
                _state.value = LearningUiState(
                    catalog.languages, settings, catalog.phrases, catalog.categories, readCustom(),
                    VocabularyReference.load(application), bonusByLanguage
                )
                PhraseSpeaker.preloadRecordings(application)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Could not read the learning content", error)
                _loadFailed.value = true
            }
        }
    }

    fun setBonusSettings(languageTag: String, next: BonusSettings) {
        val current = _state.value ?: return
        if (current.bonusByLanguage[languageTag] == next) return
        _state.value = current.copy(bonusByLanguage = current.bonusByLanguage + (languageTag to next))
        bonusStore.write(languageTag, next, current.languages.map { it.tag })
    }

    private var customStore: CustomPhraseStore? = null

    private suspend fun readCustom(): List<CustomPhrase> = withContext(Dispatchers.IO) { customStore?.read().orEmpty() }

    fun setEnabled(enabled: Boolean) = update { it.copy(enabled = enabled) }

    fun setDailyNew(language: StudyLanguage, amount: Int) = update { settings ->
        if (amount in LearningSettings.DAILY_CHOICES) settings.withSettings(language.tag) { it.copy(dailyNew = amount) } else settings
    }

    fun setSource(language: StudyLanguage, source: LearningSource) =
        update { settings -> settings.withSettings(language.tag) { it.copy(source = source) } }

    fun setShowReading(show: Boolean) = update { it.copy(showReading = show) }

    /** Saves a sentence of the learner's own when it is valid and returns the problems otherwise (empty = saved or being saved). */
    fun addCustom(entry: CustomPhrase): List<CustomPhrase.Problem> {
        val current = _state.value ?: return emptyList()
        val problems = entry.problems(current.languages)
        if (problems.isNotEmpty()) return problems
        launchGuarded {
            withContext(Dispatchers.IO) { customStore?.add(entry) }
            reloadCustom()
        }
        return emptyList()
    }

    fun removeCustom(entry: CustomPhrase) {
        launchGuarded {
            withContext(Dispatchers.IO) { customStore?.remove(entry.id) }
            reloadCustom()
        }
    }

    /** Reads the catalog again after the learner's sentences changed, so the library and the lists show them at once. */
    private suspend fun reloadCustom() {
        val current = _state.value ?: return
        val catalog = PhraseCatalog.load(getApplication())
        _state.value = current.copy(phrases = catalog.phrases, categories = catalog.categories, custom = readCustom())
    }

    fun setLanguage(language: StudyLanguage, selected: Boolean) = update { it.withLanguage(language.tag, selected) }

    fun remove(saved: SavedPhrase) {
        launchGuarded {
            dao.get(saved.phrase.id, saved.language.tag)?.let { dao.upsert(it.copy(favorite = false)) }
        }
    }

    internal fun toggleTodayFavorite(item: TodayPhrase) {
        launchGuarded {
            dao.get(item.phrase.id, item.language.tag)?.let { dao.upsert(it.copy(favorite = !it.favorite)) }
        }
    }

    // SharedPreferences.apply() changes memory at once and writes the disk in order, so the main thread is safe.
    private fun update(change: (LearningSettings) -> LearningSettings) {
        val current = _state.value ?: return
        val updated = change(current.settings)
        if (updated == current.settings) return
        _state.value = current.copy(settings = updated)
        store.write(updated)
    }

    private companion object {
        const val MINUTE_MS = 60_000L
        const val TAG = "LearningViewModel"
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
