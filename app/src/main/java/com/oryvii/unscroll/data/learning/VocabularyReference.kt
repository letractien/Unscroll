package com.oryvii.unscroll.data.learning

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Reader
import java.lang.ref.SoftReference

@Immutable
data class VocabularyCharacter(
    val text: String,
    val hanViet: String,
    val radical: String,
    val radicalName: String,
    val structure: List<String>,
    val mnemonic: String
)

@Immutable
data class VocabularyWord(
    val text: String,
    val pinyin: String,
    val meaning: String,
    val hanViet: String,
    val characters: List<VocabularyCharacter>
)

internal fun Phrase.asVocabularyWord(language: StudyLanguage) =
    VocabularyWord(text(language), reading(language).orEmpty(), meaning, "", emptyList())

@Immutable
data class VocabularyLesson(val number: Int, val words: List<VocabularyWord>)

/** Full lesson word lists. Repeated words remain in every lesson where they appear. */
@Immutable
class VocabularyReference private constructor(
    val language: String,
    val meaningLanguage: String,
    val lessons: List<VocabularyLesson>,
    /** Groups of words that fill the same slot of a sentence (people, numbers); a blank never offers two of one group. */
    val slotGroups: List<Set<String>> = emptyList()
) {
    private val wordsByText = buildMap {
        lessons.forEach { lesson -> lesson.words.forEach { word -> putIfAbsent(word.text, word) } }
    }

    internal val wordTexts: Set<String> get() = wordsByText.keys

    fun word(text: String): VocabularyWord? = wordsByText[text]

    companion object {
        const val FILE = "vocabulary.json"
        internal fun fromWordCards(language: StudyLanguage, track: List<Phrase>): VocabularyReference? {
            val cards = track.filter { it.category.kind == CategoryKind.WORD && it.category.lesson != null }
            val meaningLanguage = cards.firstOrNull()?.meaningTag ?: return null
            val lessons = cards.groupBy { checkNotNull(it.category.lesson) }.toSortedMap().map { (number, words) ->
                VocabularyLesson(number, words.map { it.asVocabularyWord(language) })
            }
            return VocabularyReference(language.tag, meaningLanguage, lessons)
        }

        private val loadLock = Mutex()
        // Held softly like PhraseCatalog: the process stays alive for the monitor service, so UI
        // reference data must be reclaimable when the UI is hidden or memory is low.
        @Volatile
        private var cache = SoftReference<VocabularyReference>(null)

        @Volatile
        private var missingAsset = false

        suspend fun load(context: Context): VocabularyReference? {
            cache.get()?.let { return it }
            if (missingAsset) return null
            return loadLock.withLock {
                cache.get()?.let { return@withLock it }
                if (missingAsset) return@withLock null
                val loaded = withContext(Dispatchers.IO) {
                    try {
                        context.applicationContext.assets.open("learning/$FILE").bufferedReader().use(::parse)
                    } catch (failure: Exception) {
                        Log.w("VocabularyReference", "Unable to read the vocabulary reference", failure)
                        missingAsset = true
                        null
                    }
                }
                if (loaded != null) cache = SoftReference(loaded)
                loaded
            }
        }

        fun clearCache() {
            cache = SoftReference(null)
        }

        internal fun parse(reader: Reader): VocabularyReference {
            val root = JsonParser.parseReader(reader).asJsonObject
            val characters = root.getAsJsonObject("characters").entrySet().associate { (text, value) ->
                val details = value.asJsonObject
                val radical = details.get("radical").asString
                val radicalName = details.get("radicalName").asString
                val structure = details.getAsJsonArray("structure").map { it.asString }
                require(radical.isNotBlank() && radicalName.isNotBlank() &&
                    structure.isNotEmpty() && structure.none { it.isBlank() }) {
                    "Incomplete character details for $text"
                }
                val mnemonic = details.get("mnemonic")?.asString.orEmpty()
                text to VocabularyCharacter(text, "", radical, radicalName, structure, mnemonic)
            }
            val lessons = root.getAsJsonArray("lessons").map { value ->
                val lesson = value.asJsonObject
                val words = lesson.getAsJsonArray("words").map { entry ->
                    val word = entry.asJsonObject
                    val text = word.get("text").asString
                    val pinyin = word.get("pinyin").asString
                    val meaning = word.get("meaning").asString
                    val hanViet = word.get("hanViet").asString
                    val letters = text.codePoints().toArray()
                    val readings = hanViet.split(' ')
                    require(letters.isNotEmpty() && pinyin.isNotBlank() && meaning.isNotBlank() &&
                        letters.size == readings.size && readings.none { it.isBlank() }) {
                        "Incomplete vocabulary entry for $text"
                    }
                    val parts = letters.mapIndexed { index, code ->
                        characters.getValue(String(Character.toChars(code))).copy(hanViet = readings[index])
                    }
                    VocabularyWord(text, pinyin, meaning, hanViet, parts)
                }
                VocabularyLesson(lesson.get("number").asInt, words)
            }
            val slotGroups = root.getAsJsonArray("slotGroups")?.map { group -> group.asJsonArray.mapTo(LinkedHashSet()) { it.asString } }.orEmpty()
            return VocabularyReference(root.get("language").asString, root.get("meaningLanguage").asString, lessons, slotGroups)
        }
    }
}
