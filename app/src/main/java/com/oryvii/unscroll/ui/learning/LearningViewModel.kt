package com.oryvii.unscroll.ui.learning

import com.oryvii.unscroll.util.launchGuarded
import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.oryvii.unscroll.data.AppDatabase
import com.oryvii.unscroll.data.learning.LearningSettings
import com.oryvii.unscroll.data.learning.LearningSettingsStore
import com.oryvii.unscroll.data.learning.Phrase
import com.oryvii.unscroll.data.learning.PhraseCatalog
import com.oryvii.unscroll.data.learning.StudyLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A sentence the learner saved, in the language they saved it in. */
data class SavedPhrase(val phrase: Phrase, val language: StudyLanguage)

/** The languages on offer (from the content registry) and the learner's current choices. */
data class LearningUiState(val languages: List<StudyLanguage>, val settings: LearningSettings)

class LearningViewModel(application: Application) : AndroidViewModel(application) {
    private val store = LearningSettingsStore(application)
    private val dao = AppDatabase.getDatabase(application).phraseProgressDao()

    private val _state = MutableStateFlow<LearningUiState?>(null)

    /** null until the content registry has been read. */
    val state: StateFlow<LearningUiState?> = _state

    private val _loadFailed = MutableStateFlow(false)

    /** true when the content registry could not be read (corrupt or missing data files). */
    val loadFailed: StateFlow<Boolean> = _loadFailed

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
                _state.value = LearningUiState(catalog.languages, settings)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Could not read the learning content", error)
                _loadFailed.value = true
            }
        }
    }

    fun setEnabled(enabled: Boolean) = update { it.copy(enabled = enabled) }

    fun setLanguage(language: StudyLanguage, selected: Boolean) = update { it.withLanguage(language.tag, selected) }

    fun remove(saved: SavedPhrase) {
        launchGuarded {
            dao.get(saved.phrase.id, saved.language.tag)?.let { dao.upsert(it.copy(favorite = false)) }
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
        const val TAG = "LearningViewModel"
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
