package com.oryvii.unscroll.ui.learning

import com.oryvii.unscroll.util.launchGuarded
import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.oryvii.unscroll.data.AppDatabase
import com.oryvii.unscroll.data.learning.Category
import com.oryvii.unscroll.data.learning.CustomPhrase
import com.oryvii.unscroll.data.learning.CustomPhraseStore
import com.oryvii.unscroll.data.learning.LearningSource
import com.oryvii.unscroll.data.learning.LearningSettings
import com.oryvii.unscroll.data.learning.LearningSettingsStore
import com.oryvii.unscroll.data.learning.Phrase
import com.oryvii.unscroll.data.learning.PhraseCatalog
import com.oryvii.unscroll.data.learning.StudyLanguage
import com.oryvii.unscroll.data.learning.VocabularyReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.util.Calendar

/** A sentence the learner saved, in the language they saved it in. */
data class SavedPhrase(val phrase: Phrase, val language: StudyLanguage)

/** A sentence shown to the learner today, with its study status and bookmark state. */
data class TodayPhrase(
    val phrase: Phrase,
    val language: StudyLanguage,
    val isNewToday: Boolean,
    val favorite: Boolean
)

/** The languages on offer (from the content registry) and the learner's current choices. */
data class LearningUiState(
    val languages: List<StudyLanguage>,
    val settings: LearningSettings,
    /** Every sentence of the content, for the browsable library. */
    val phrases: List<Phrase> = emptyList(),
    val categories: List<Category> = emptyList(),
    /** The sentences the learner added, oldest first. */
    val custom: List<CustomPhrase> = emptyList(),
    val vocabulary: VocabularyReference? = null
)

class LearningViewModel(application: Application) : AndroidViewModel(application) {
    private val store = LearningSettingsStore(application)
    private val dao = AppDatabase.getDatabase(application).phraseProgressDao()
    private val dayStartMs = startOfTodayMs()

    private val _state = MutableStateFlow<LearningUiState?>(null)

    /** null until the content registry has been read. */
    val state: StateFlow<LearningUiState?> = _state

    private val _loadFailed = MutableStateFlow(false)

    /** true when the content registry could not be read (corrupt or missing data files). */
    val loadFailed: StateFlow<Boolean> = _loadFailed

    /** Sentences studied today, newest first. */
    val today: StateFlow<List<TodayPhrase>> = dao.observeSeenSince(dayStartMs)
        .map { rows ->
            val catalog = PhraseCatalog.load(application)
            val start = startOfTodayMs()
            rows.filter { it.lastSeenAt >= start }.mapNotNull { row ->
                val phrase = catalog.phrase(row.phraseId)
                val language = catalog.language(row.language)
                if (phrase != null && language != null) {
                    TodayPhrase(
                        phrase = phrase,
                        language = language,
                        isNewToday = row.firstSeenAt >= start,
                        favorite = row.favorite
                    )
                } else null
            }
        }
        .catch { error ->
            Log.e(TAG, "Could not load sentences studied today", error)
            emit(emptyList())
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** The ids of the sentences ever seen, by language tag: the card of the first lessons shows which lesson is open. */
    val seenIds: StateFlow<Map<String, Set<String>>> = dao.observeSeenSince(0L)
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
                val settings = withContext(Dispatchers.IO) { store.read(catalog.languages) }
                customStore = CustomPhraseStore(application, catalog.meaningLanguage)
                _state.value = LearningUiState(
                    catalog.languages, settings, catalog.phrases, catalog.categories, readCustom(),
                    VocabularyReference.load(application)
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Could not read the learning content", error)
                _loadFailed.value = true
            }
        }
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

    fun toggleTodayFavorite(item: TodayPhrase) {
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

    private fun startOfTodayMs(): Long = Calendar.getInstance().run {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        timeInMillis
    }

    private companion object {
        const val TAG = "LearningViewModel"
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
