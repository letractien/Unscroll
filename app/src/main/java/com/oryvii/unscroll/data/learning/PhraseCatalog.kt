package com.oryvii.unscroll.data.learning

import android.content.Context
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.lang.ref.SoftReference
import java.util.Locale

/**
 * Loads the learning content from `assets/learning/`: `manifest.json` (languages, pools, categories)
 * and `phrases/<category id>.json`. The formats are specified by the JSON Schemas in
 * `app/learning-schema/`; docs/LEARNING_CONTENT.md explains how to add a sentence, a category or a language.
 * The code contains no words, sentences or names of languages or categories.
 *
 * Read off the main thread when first needed. The process lives as long as the background service,
 * so the result is held through a [SoftReference]: the system can reclaim it when memory is short
 * and re-reading costs a few milliseconds.
 */
object PhraseCatalog {
    private const val ROOT = "learning"
    private const val MANIFEST = "manifest.json"
    private const val SUPPORTED_FORMAT = 1

    @Volatile
    private var cached = SoftReference<Catalog>(null)
    private val loadLock = Mutex()

    suspend fun load(context: Context): Catalog = cached.get() ?: loadLock.withLock {
        cached.get() ?: withContext(Dispatchers.IO) {
            val assets = context.applicationContext.assets
            parse { path -> assets.open("$ROOT/$path") }
        }.also { cached = SoftReference(it) }
    }

    /**
     * [open] opens a file by its path below `learning/`; it is a parameter so unit tests can read the
     * real assets, or small fixtures, straight from disk. Parsing is strict on purpose: an unknown or
     * missing field, a wrong level, a text missing in some language, a duplicate id, or a tag that is
     * not canonical BCP 47 throws, so an authoring mistake fails a unit test instead of reaching users.
     */
    internal fun parse(open: (path: String) -> InputStream): Catalog {
        val manifest = JsonReader(open(MANIFEST).bufferedReader()).use { reader ->
            readManifest(reader).also { reader.requireEnd(MANIFEST) }
        }
        val phrases = manifest.categories.flatMap { category ->
            val path = "phrases/${category.id}.json"
            val inCategory = JsonReader(open(path).bufferedReader()).use { reader ->
                readArray(reader) { readPhrase(reader, path, category, manifest) }.also { reader.requireEnd(path) }
            }
            require(inCategory.isNotEmpty()) { "$path: has no phrases" }
            inCategory
        }
        val duplicates = phrases.groupBy { it.id }.filterValues { it.size > 1 }.keys
        require(duplicates.isEmpty()) { "Duplicate phrase ids: $duplicates" }
        return Catalog(manifest.meaningLanguage, manifest.languages, manifest.pools, manifest.categories, phrases)
    }

    // --- manifest ---------------------------------------------------------------------------

    private class Manifest(
        val meaningLanguage: String,
        val languages: List<StudyLanguage>,
        val pools: List<ContentPool>,
        val levelPools: Map<Level, String>,
        val categories: List<Category>
    ) {
        val languageTags: Set<String> = languages.mapTo(LinkedHashSet()) { it.tag }
        val readingTags: Set<String> = languages.filter { it.hasReading }.mapTo(LinkedHashSet()) { it.tag }
    }

    private fun readManifest(reader: JsonReader): Manifest {
        var formatVersion: Int? = null
        var meaning: String? = null
        var languages: List<StudyLanguage>? = null
        var pools: List<ContentPool>? = null
        var levelPools: Map<String, String>? = null
        var categories: List<Category>? = null
        reader.beginObject()
        val seen = HashSet<String>()
        while (reader.hasNext()) {
            when (val name = reader.nextName().also { require(seen.add(it)) { "$MANIFEST: duplicate field '$it'" } }) {
                "formatVersion" -> formatVersion = reader.strictInt()
                "meaningLanguage" -> meaning = reader.strictString()
                "languages" -> languages = readArray(reader) { readLanguage(reader) }
                "pools" -> pools = readArray(reader) { readPool(reader) }
                "levelPools" -> levelPools = readStringMap(reader, MANIFEST)
                "categories" -> categories = readArray(reader) { readCategory(reader) }
                else -> throw IllegalArgumentException("$MANIFEST: unknown field '$name'")
            }
        }
        reader.endObject()

        require(formatVersion == SUPPORTED_FORMAT) { "$MANIFEST: unsupported formatVersion $formatVersion" }
        val meaningTag = requireTag(meaning ?: missing("meaningLanguage"), "meaningLanguage")
        val allLanguages = languages ?: missing("languages")
        val allPools = pools ?: missing("pools")
        val allCategories = categories ?: missing("categories")

        require(allLanguages.isNotEmpty()) { "$MANIFEST: needs at least one language" }
        requireUnique(allLanguages.map { it.tag }, "language tag")
        require(meaningTag !in allLanguages.map { it.tag }) { "$MANIFEST: the meaning language cannot also be a study language" }
        require(allPools.isNotEmpty()) { "$MANIFEST: needs at least one pool" }
        requireUnique(allPools.map { it.id }, "pool id")
        require(allCategories.isNotEmpty()) { "$MANIFEST: needs at least one category" }
        requireUnique(allCategories.map { it.id }, "category id")
        requireUnique(allCategories.map { it.idPrefix }, "category idPrefix")
        val poolIds = allPools.mapTo(HashSet()) { it.id }
        allCategories.forEach { require(it.poolId in poolIds) { "$MANIFEST: category '${it.id}' uses unknown pool '${it.poolId}'" } }

        val byLevel = (levelPools ?: missing("levelPools")).mapKeys { (name, _) ->
            Level.entries.firstOrNull { it.name == name } ?: throw IllegalArgumentException("$MANIFEST: unknown level '$name'")
        }
        byLevel.values.forEach { require(it in poolIds) { "$MANIFEST: levelPools uses unknown pool '$it'" } }

        return Manifest(meaningTag, allLanguages, allPools, byLevel, allCategories)
    }

    private fun readLanguage(reader: JsonReader): StudyLanguage {
        var tag: String? = null
        var name: String? = null
        var speech: String? = null
        var readingSystem: String? = null
        reader.beginObject()
        val seen = HashSet<String>()
        while (reader.hasNext()) {
            when (val field = reader.nextName().also { require(seen.add(it)) { "duplicate field '$it'" } }) {
                "tag" -> tag = reader.strictString()
                "name" -> name = reader.strictString()
                "speech" -> speech = reader.strictString()
                "readingSystem" -> readingSystem = reader.strictString()
                else -> throw IllegalArgumentException("$MANIFEST: unknown language field '$field'")
            }
        }
        reader.endObject()
        val languageTag = requireTag(tag ?: missing("language tag"), "language tag")
        require(!name.isNullOrBlank()) { "$MANIFEST: language '$languageTag' needs a name" }
        require(readingSystem == null || readingSystem.isNotBlank()) { "$MANIFEST: language '$languageTag' has a blank readingSystem" }
        val speechTag = requireTag(speech ?: missing("language speech"), "language speech")
        return StudyLanguage(languageTag, name, Locale.forLanguageTag(speechTag), readingSystem)
    }

    private fun readPool(reader: JsonReader): ContentPool {
        var id: String? = null
        var weight: Int? = null
        reader.beginObject()
        val seen = HashSet<String>()
        while (reader.hasNext()) {
            when (val field = reader.nextName().also { require(seen.add(it)) { "duplicate field '$it'" } }) {
                "id" -> id = reader.strictString()
                "weight" -> weight = reader.strictInt()
                else -> throw IllegalArgumentException("$MANIFEST: unknown pool field '$field'")
            }
        }
        reader.endObject()
        require(!id.isNullOrBlank()) { "$MANIFEST: a pool needs an id" }
        require(weight != null && weight in 1..100) { "$MANIFEST: pool '$id' needs a weight from 1 to 100" }
        return ContentPool(id, weight)
    }

    private fun readCategory(reader: JsonReader): Category {
        var id: String? = null
        var prefix: String? = null
        var pool: String? = null
        var titles: Map<String, String>? = null
        reader.beginObject()
        val seen = HashSet<String>()
        while (reader.hasNext()) {
            when (val field = reader.nextName().also { require(seen.add(it)) { "duplicate field '$it'" } }) {
                "id" -> id = reader.strictString()
                "idPrefix" -> prefix = reader.strictString()
                "pool" -> pool = reader.strictString()
                "title" -> titles = readStringMap(reader, MANIFEST)
                else -> throw IllegalArgumentException("$MANIFEST: unknown category field '$field'")
            }
        }
        reader.endObject()
        require(!id.isNullOrBlank()) { "$MANIFEST: a category needs an id" }
        require(!prefix.isNullOrBlank()) { "$MANIFEST: category '$id' needs an idPrefix" }
        require(!pool.isNullOrBlank()) { "$MANIFEST: category '$id' needs a pool" }
        require(titles != null && Category.FALLBACK_UI_LANGUAGE in titles) {
            "$MANIFEST: category '$id' needs a title in '${Category.FALLBACK_UI_LANGUAGE}'"
        }
        titles.forEach { (language, title) -> require(language.isNotBlank() && title.isNotBlank()) { "$MANIFEST: blank title in category '$id'" } }
        return Category(id, prefix, pool, titles)
    }

    // --- phrases ----------------------------------------------------------------------------

    private fun readPhrase(reader: JsonReader, path: String, category: Category, manifest: Manifest): Phrase {
        var id: String? = null
        var levelName: String? = null
        var frequency: Int? = null
        var text: Map<String, String>? = null
        var reading: Map<String, String>? = null
        var note: Map<String, String>? = null
        reader.beginObject()
        val seen = HashSet<String>()
        while (reader.hasNext()) {
            when (val field = reader.nextName().also { require(seen.add(it)) { "duplicate field '$it'" } }) {
                "id" -> id = reader.strictString()
                "level" -> levelName = reader.strictString()
                "frequency" -> frequency = reader.strictInt()
                "text" -> text = readStringMap(reader, path)
                "reading" -> reading = readStringMap(reader, path)
                "note" -> note = readStringMap(reader, path)
                else -> throw IllegalArgumentException("$path: unknown field '$field'")
            }
        }
        reader.endObject()

        require(!id.isNullOrBlank()) { "$path: a phrase has no id" }
        val level = Level.entries.firstOrNull { it.name == levelName }
            ?: throw IllegalArgumentException("$path: $id has unknown level '$levelName'")
        require(frequency != null && frequency in 1..5) { "$path: $id needs a frequency from 1 to 5" }

        val texts = text ?: throw IllegalArgumentException("$path: $id has no 'text'")
        val expectedTexts = manifest.languageTags + manifest.meaningLanguage
        require(texts.keys == expectedTexts) { "$path: $id has text for ${texts.keys}, expected exactly $expectedTexts" }
        val readings = reading.orEmpty()
        require(readings.keys == manifest.readingTags) {
            "$path: $id has readings for ${readings.keys}, expected exactly ${manifest.readingTags}"
        }
        val notes = note ?: throw IllegalArgumentException("$path: $id has no 'note'")
        require(notes.keys == setOf(manifest.meaningLanguage)) { "$path: $id needs exactly one note, in '${manifest.meaningLanguage}'" }
        (texts.values + readings.values + notes.values).forEach { require(it.isNotBlank()) { "$path: $id has a blank text" } }

        val poolId = manifest.levelPools[level] ?: category.poolId
        return Phrase(id, category, level, frequency, poolId, texts, readings, notes, manifest.meaningLanguage)
    }

    // --- helpers ----------------------------------------------------------------------------

    private fun requireTag(tag: String, what: String): String {
        require(Locale.forLanguageTag(tag).toLanguageTag() == tag) { "$MANIFEST: $what '$tag' is not a canonical BCP 47 tag" }
        return tag
    }

    private fun requireUnique(values: List<String>, what: String) {
        val duplicates = values.groupBy { it }.filterValues { it.size > 1 }.keys
        require(duplicates.isEmpty()) { "$MANIFEST: duplicate $what $duplicates" }
    }

    private fun missing(field: String): Nothing = throw IllegalArgumentException("$MANIFEST: missing '$field'")

    private fun readStringMap(reader: JsonReader, path: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        reader.beginObject()
        while (reader.hasNext()) {
            val key = reader.nextName()
            require(map.put(key, reader.strictString()) == null) { "$path: duplicate key '$key'" }
        }
        reader.endObject()
        return map
    }

    private inline fun <T> readArray(reader: JsonReader, readElement: () -> T): List<T> {
        val result = mutableListOf<T>()
        reader.beginArray()
        while (reader.hasNext()) result += readElement()
        reader.endArray()
        return result
    }
}

// Gson's nextString()/nextInt() convert between JSON strings and numbers; the schemas do not.
private fun JsonReader.strictString(): String {
    check(peek() == JsonToken.STRING) { "expected a JSON string at $path" }
    return nextString()
}

private fun JsonReader.strictInt(): Int {
    check(peek() == JsonToken.NUMBER) { "expected a JSON number at $path" }
    return nextInt()
}

private fun JsonReader.requireEnd(path: String) {
    check(peek() == JsonToken.END_DOCUMENT) { "$path: unexpected data after the end of the document" }
}
