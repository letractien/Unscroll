package com.oryvii.unscroll.ui.block

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.oryvii.unscroll.data.AppDatabase
import com.oryvii.unscroll.data.learning.LearningSettingsStore
import com.oryvii.unscroll.data.learning.PhraseCatalog
import com.oryvii.unscroll.data.learning.PhraseRepository
import com.oryvii.unscroll.data.learning.ReviewSchedule
import com.oryvii.unscroll.data.learning.ShownPhrase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Learning state of the block screen. It survives rotation, so the sentence being studied and the
 * "reading, do not auto close" flag are not lost. A failure in the learning part must never break the
 * block screen: the card just does not appear.
 */
class BlockViewModel(application: Application, private val saved: SavedStateHandle) : AndroidViewModel(application) {
    private val settingsStore = LearningSettingsStore(application)
    private val repository = PhraseRepository(
        dao = AppDatabase.getDatabase(application).phraseProgressDao(),
        catalog = { PhraseCatalog.load(application) },
        settings = { catalog -> settingsStore.read(catalog.languages) }
    )

    private val _card = MutableStateFlow<PhraseCardState?>(null)
    val card: StateFlow<PhraseCardState?> = _card

    private var loadJob: Job? = null

    init {
        load()
    }

    /** The activity is still alive and got another block: a sentence is picked again. */
    fun onBlockedAgain() {
        load()
    }

    fun toggleFavorite() {
        val card = _card.value ?: return
        viewModelScope.launch {
            guarded {
                repository.setFavorite(card.phrase.id, card.language.tag, !card.favorite)?.let { updated ->
                    _card.value = _card.value?.copy(favorite = updated.favorite)
                }
            }
        }
    }

    fun rate(remembered: Boolean) {
        val card = _card.value ?: return
        viewModelScope.launch {
            guarded {
                repository.rate(card.phrase.id, card.language.tag, remembered)?.let { updated ->
                    _card.value = _card.value?.copy(
                        rating = remembered,
                        daysUntilReview = ReviewSchedule.daysUntilNextReview(updated, repository.now())
                    )
                }
            }
        }
    }

    private fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            guarded {
                val shown = repository.next()
                val current = _card.value
                // The same sentence again (reopened within the reuse window): keep the rating state.
                _card.value = if (shown != null && current != null &&
                    current.phrase.id == shown.phrase.id && current.language == shown.language
                ) {
                    current.copy(references = shown.references)
                } else {
                    shown?.toCardState()
                }
            }
        }
    }

    private fun ShownPhrase.toCardState() = PhraseCardState(
        phrase = phrase,
        language = language,
        references = references,
        favorite = progress.favorite
    )

    private suspend fun guarded(block: suspend () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e(TAG, "Language learning failed; the block screen carries on without a card", error)
        }
    }

    private companion object {
        const val TAG = "BlockViewModel"
    }
}
