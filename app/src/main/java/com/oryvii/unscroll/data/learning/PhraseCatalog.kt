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

    /** How many wrong options a sentence brings for its question (the question has the right one and these). */
    const val DISTRACTOR_COUNT = 3

    private class MergedCache(val base: Catalog, val revision: Long, val catalog: Catalog)

    @Volatile
    private var cached = SoftReference<Catalog>(null)

    @Volatile
    private var mergedCache = SoftReference<MergedCache>(null)
    private val loadLock = Mutex()
    private val mergeLock = Mutex()

    /** The built-in content plus the learner's own sentences; cached until custom sentences change. */
    suspend fun load(context: Context): Catalog {
        val base = loadBuiltIn(context)
        val revision = CustomPhraseStore.revision()
        mergedCache.get()?.takeIf { it.base === base && it.revision == revision }?.let { return it.catalog }
        return mergeLock.withLock {
            val currentRevision = CustomPhraseStore.revision()
            mergedCache.get()?.takeIf { it.base === base && it.revision == currentRevision }?.let { return@withLock it.catalog }
            withContext(Dispatchers.IO) {
                val app = context.applicationContext
                val custom = CustomPhraseStore(app, base.meaningLanguage).read()
                val merged = if (custom.isEmpty()) base
                else CustomPhrases.merge(base, custom, app.getString(com.oryvii.unscroll.R.string.learning_custom_category))
                mergedCache = SoftReference(MergedCache(base, currentRevision, merged))
                merged
            }
        }
    }

    /** Only the content shipped in `assets/learning/`. */
    suspend fun loadBuiltIn(context: Context): Catalog = cached.get() ?: loadLock.withLock {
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
        val firstTag = manifest.languages.first().tag
        val firstCategory = manifest.categories.first().id
        val perLanguageFiles = try {
            open("phrases/$firstTag/$firstCategory.json").close()
            true
        } catch (_: Exception) {
            false
        }
        val phrases = manifest.categories.flatMap { category ->
            val inCategory = if (perLanguageFiles) {
                readCategoryAcrossLanguageFiles(open, category, manifest)
            } else {
                val path = "phrases/${category.id}.json"
                JsonReader(open(path).bufferedReader()).use { reader ->
                    readArray(reader) { readPhrase(reader, path, category, manifest) }.also { reader.requireEnd(path) }
                }
            }
            require(inCategory.isNotEmpty()) { "phrases/${category.id}: has no phrases" }
            inCategory
        }
        val duplicates = phrases.groupBy { it.id }.filterValues { it.size > 1 }.keys
        require(duplicates.isEmpty()) { "Duplicate phrase ids: $duplicates" }
        return Catalog(manifest.meaningLanguage, manifest.languages, manifest.pools, manifest.categories, phrases)
    }

    private fun readCategoryAcrossLanguageFiles(
        open: (path: String) -> InputStream,
        category: Category,
        manifest: Manifest
    ): List<Phrase> {
        val covered = manifest.languages.filter { category.covers(it.tag) }
        val byLanguage = covered.associateWith { language ->
            val path = "phrases/${language.tag}/${category.id}.json"
            val singleManifest = Manifest(
                meaningLanguage = manifest.meaningLanguage,
                languages = listOf(language),
                pools = manifest.pools,
                levelPools = manifest.levelPools,
                categories = manifest.categories
            )
            val list = JsonReader(open(path).bufferedReader()).use { reader ->
                readArray(reader) { readPhrase(reader, path, category, singleManifest) }.also { reader.requireEnd(path) }
            }
            require(list.isNotEmpty()) { "$path: has no phrases" }
            list
        }
        val primaryList = byLanguage.getValue(covered.first())
        val expectedIds = primaryList.map { it.id }
        byLanguage.forEach { (lang, list) ->
            require(list.map { it.id } == expectedIds) {
                "phrases/${lang.tag}/${category.id}.json ids do not match ${covered.first().tag}"
            }
        }
        return primaryList.indices.map { idx ->
            val base = primaryList[idx]
            val texts = LinkedHashMap<String, String>()
            val readings = LinkedHashMap<String, String>()
            val readingAlternatives = LinkedHashMap<String, List<String>>()
            val grammars = LinkedHashMap<String, String>()
            val overrides = LinkedHashMap<String, Level>()
            val distractors = LinkedHashMap<String, List<String>>()
            val distractorReadings = LinkedHashMap<String, List<String>>()
            val leadIns = LinkedHashMap<String, String>()
            val leadInReadings = LinkedHashMap<String, String>()
            val clozes = LinkedHashMap<String, List<String>>()
            covered.forEach { lang ->
                val p = byLanguage.getValue(lang)[idx]
                texts[lang.tag] = p.text(lang)
                p.reading(lang)?.let { readings[lang.tag] = it }
                p.alternativeReadings(lang).takeIf { it.isNotEmpty() }?.let { readingAlternatives[lang.tag] = it }
                grammars[lang.tag] = p.grammar(lang)
                if (p.level(lang) != base.level) overrides[lang.tag] = p.level(lang)
                val d = p.distractors(lang)
                if (d.isNotEmpty()) distractors[lang.tag] = d
                val dr = p.distractorReadings(lang)
                if (dr.isNotEmpty()) distractorReadings[lang.tag] = dr
                p.leadIn(lang)?.let { leadIns[lang.tag] = it }
                p.leadInReading(lang)?.let { leadInReadings[lang.tag] = it }
                p.leadInMeaning?.let { leadIns[manifest.meaningLanguage] = it }
                p.cloze(lang).takeIf { it.isNotEmpty() }?.let { clozes[lang.tag] = it }
            }
            texts[manifest.meaningLanguage] = base.meaning
            val notes = mapOf(manifest.meaningLanguage to base.note)
            Phrase(
                id = base.id,
                category = category,
                level = base.level,
                frequency = base.frequency,
                poolId = base.poolId,
                texts = texts,
                readings = readings,
                notes = notes,
                grammars = grammars,
                meaningTag = manifest.meaningLanguage,
                levelOverrides = overrides,
                distractors = distractors,
                distractorReadings = distractorReadings,
                leadIns = leadIns,
                leadInReadings = leadInReadings,
                clozes = clozes,
                readingAlternatives = readingAlternatives,
                meaningDistractors = byLanguage.values.firstNotNullOfOrNull { list ->
                    list[idx].meaningDistractors.takeIf { it.isNotEmpty() }
                }.orEmpty()
            )
        }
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
        allLanguages.forEach { language ->
            language.startWith.forEach { id ->
                require(allCategories.any { it.id == id }) { "$MANIFEST: language '${language.tag}' starts with unknown category '$id'" }
            }
        }
        val poolIds = allPools.mapTo(HashSet()) { it.id }
        allCategories.forEach { category ->
            category.languages?.forEach { tag ->
                require(allLanguages.any { it.tag == tag }) { "$MANIFEST: category '${category.id}' names unknown language '$tag'" }
            }
        }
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
        var levelNames: List<String>? = null
        var simplestFirst = false
        var startWith: List<String> = emptyList()
        reader.beginObject()
        val seen = HashSet<String>()
        while (reader.hasNext()) {
            when (val field = reader.nextName().also { require(seen.add(it)) { "duplicate field '$it'" } }) {
                "tag" -> tag = reader.strictString()
                "name" -> name = reader.strictString()
                "speech" -> speech = reader.strictString()
                "readingSystem" -> readingSystem = reader.strictString()
                "levels" -> levelNames = readArray(reader) { reader.strictString() }
                "simplestFirst" -> simplestFirst = reader.nextBoolean()
                "startWith" -> startWith = readArray(reader) { reader.strictString() }
                else -> throw IllegalArgumentException("$MANIFEST: unknown language field '$field'")
            }
        }
        reader.endObject()
        val languageTag = requireTag(tag ?: missing("language tag"), "language tag")
        require(!name.isNullOrBlank()) { "$MANIFEST: language '$languageTag' needs a name" }
        require(readingSystem == null || readingSystem.isNotBlank()) { "$MANIFEST: language '$languageTag' has a blank readingSystem" }
        val speechTag = requireTag(speech ?: missing("language speech"), "language speech")
        val levels = levelNames.orEmpty().map { levelName ->
            Level.entries.firstOrNull { it.name == levelName }
                ?: throw IllegalArgumentException("$MANIFEST: language '$languageTag' has unknown level '$levelName'")
        }
        require(levels.size == levels.toSet().size) { "$MANIFEST: language '$languageTag' lists a level twice" }
        require(levelNames == null || levels.isNotEmpty()) { "$MANIFEST: language '$languageTag' has an empty 'levels'" }
        require(startWith.size == startWith.toSet().size && startWith.all { it.isNotBlank() }) {
            "$MANIFEST: language '$languageTag' has a blank or repeated id in 'startWith'"
        }
        return StudyLanguage(languageTag, name, Locale.forLanguageTag(speechTag), readingSystem, levels, simplestFirst, startWith)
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
        var shortTitles = emptyMap<String, String>()
        var kind = CategoryKind.SENTENCE
        var languages: Set<String>? = null
        var lesson: Int? = null
        var advanced = false
        reader.beginObject()
        val seen = HashSet<String>()
        while (reader.hasNext()) {
            when (val field = reader.nextName().also { require(seen.add(it)) { "duplicate field '$it'" } }) {
                "id" -> id = reader.strictString()
                "idPrefix" -> prefix = reader.strictString()
                "pool" -> pool = reader.strictString()
                "title" -> titles = readStringMap(reader, MANIFEST)
                "shortTitle" -> shortTitles = readStringMap(reader, MANIFEST)
                "kind" -> {
                    val name = reader.strictString()
                    kind = CategoryKind.entries.firstOrNull { it.name.lowercase() == name }
                        ?: throw IllegalArgumentException("$MANIFEST: category has unknown kind '$name'")
                }
                "languages" -> languages = readArray(reader) { reader.strictString() }.toSet()
                "lesson" -> lesson = reader.strictInt()
                "advanced" -> {
                    require(reader.peek() == JsonToken.BOOLEAN) { "$MANIFEST: advanced must be a boolean" }
                    advanced = reader.nextBoolean()
                }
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
        require(shortTitles.all { (language, title) -> language.isNotBlank() && title.isNotBlank() }) {
            "$MANIFEST: blank short title in category '$id'"
        }
        require(languages == null || languages.isNotEmpty()) { "$MANIFEST: category '$id' has an empty 'languages'" }
        require(lesson == null || lesson >= 1) { "$MANIFEST: category '$id' needs a lesson of 1 or more" }
        require(!advanced || kind == CategoryKind.SENTENCE && lesson != null) {
            "$MANIFEST: advanced category '$id' must be a lesson's sentence category"
        }
        return Category(id, prefix, pool, titles, kind, languages, lesson, shortTitles, advanced)
    }

    // --- phrases ----------------------------------------------------------------------------

    private fun readPhrase(reader: JsonReader, path: String, category: Category, manifest: Manifest): Phrase {
        var id: String? = null
        var levelName: String? = null
        var frequency: Int? = null
        var text: Map<String, String>? = null
        var reading: Map<String, String>? = null
        var readingAlternatives: Map<String, List<String>>? = null
        var note: Map<String, String>? = null
        var grammar: Map<String, String>? = null
        var levelNames: Map<String, String>? = null
        var distractors: Map<String, List<String>>? = null
        var distractorReadings: Map<String, List<String>>? = null
        var meaningDistractors: List<String>? = null
        var leadIn: Map<String, String>? = null
        var leadInReading: Map<String, String>? = null
        var cloze: Map<String, List<String>>? = null
        reader.beginObject()
        val seen = HashSet<String>()
        while (reader.hasNext()) {
            when (val field = reader.nextName().also { require(seen.add(it)) { "duplicate field '$it'" } }) {
                "distractors" -> distractors = readStringListMap(reader, path)
                "distractorReadings" -> distractorReadings = readStringListMap(reader, path)
                "meaningDistractors" -> meaningDistractors = readArray(reader) { reader.strictString() }
                "leadIn" -> leadIn = readStringMap(reader, path)
                "leadInReading" -> leadInReading = readStringMap(reader, path)
                "cloze" -> cloze = readStringListMap(reader, path)
                "id" -> id = reader.strictString()
                "level" -> levelName = reader.strictString()
                "frequency" -> frequency = reader.strictInt()
                "text" -> text = readStringMap(reader, path)
                "reading" -> reading = readStringMap(reader, path)
                "readingAlternatives" -> readingAlternatives = readStringListMap(reader, path)
                "note" -> note = readStringMap(reader, path)
                "grammar" -> grammar = readStringMap(reader, path)
                "levels" -> levelNames = readStringMap(reader, path)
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
        meaningDistractors?.let { choices ->
            val keys = choices.map { it.trim().lowercase() }
            require(keys.size == DISTRACTOR_COUNT && keys.toSet().size == keys.size &&
                keys.none { it.isEmpty() || it == texts.getValue(manifest.meaningLanguage).trim().lowercase() }) {
                "$path: $id needs three distinct wrong meanings"
            }
        }
        val readings = reading.orEmpty()
        require(readings.keys == manifest.readingTags) {
            "$path: $id has readings for ${readings.keys}, expected exactly ${manifest.readingTags}"
        }
        val alternatives = readingAlternatives.orEmpty()
        alternatives.forEach { (tag, list) ->
            require(tag in readings && list.isNotEmpty() && list.distinct().size == list.size &&
                list.none { it.isBlank() || it == readings[tag] }
            ) { "$path: $id has invalid alternative readings for '$tag'" }
        }
        val notes = note ?: throw IllegalArgumentException("$path: $id has no 'note'")
        require(notes.keys == setOf(manifest.meaningLanguage)) { "$path: $id needs exactly one note, in '${manifest.meaningLanguage}'" }
        val grammars = grammar ?: throw IllegalArgumentException("$path: $id has no 'grammar'")
        require(grammars.keys == manifest.languageTags) {
            "$path: $id has grammar hints for ${grammars.keys}, expected exactly ${manifest.languageTags}"
        }
        val leadIns = leadIn.orEmpty()
        val leadInReadings = leadInReading.orEmpty()
        (texts.values + readings.values + notes.values + grammars.values + leadIns.values + leadInReadings.values).forEach {
            require(it.isNotBlank()) { "$path: $id has a blank text" }
        }

        val overrides = levelNames.orEmpty().mapValues { (tag, name) ->
            require(tag in manifest.languageTags) { "$path: $id has a level for '$tag', which is not a study language" }
            Level.entries.firstOrNull { it.name == name }
                ?: throw IllegalArgumentException("$path: $id has unknown level '$name' for '$tag'")
        }

        val wrong = distractors.orEmpty()
        val wrongReadings = distractorReadings.orEmpty()
        require(wrong.keys.all { it in manifest.languageTags }) { "$path: $id has distractors for a language that is not a study language" }
        wrong.forEach { (tag, list) ->
            require(list.size == DISTRACTOR_COUNT) { "$path: $id needs exactly $DISTRACTOR_COUNT distractors for '$tag'" }
            require(list.all { it.isNotBlank() } && list.toSet().size == list.size && texts.getValue(tag) !in list) {
                "$path: $id has a blank, repeated or correct distractor for '$tag'"
            }
        }
        require(wrongReadings.keys == wrong.keys.filter { it in manifest.readingTags }.toSet()) {
            "$path: $id needs distractorReadings exactly for the distractors of languages with a reading system"
        }
        wrongReadings.forEach { (tag, list) ->
            require(list.size == DISTRACTOR_COUNT && list.all { it.isNotBlank() }) { "$path: $id needs $DISTRACTOR_COUNT readings of distractors for '$tag'" }
        }

        val clozes = cloze.orEmpty()
        clozes.forEach { (tag, list) ->
            require(tag in manifest.languageTags) { "$path: $id has a cloze for '$tag', which is not a study language" }
            require((list.size == 1 || list.size == ExerciseEngine.OPTION_COUNT) &&
                list.all { it.isNotBlank() } && list.toSet().size == list.size
            ) {
                "$path: $id needs one cloze answer or ${ExerciseEngine.OPTION_COUNT} different cloze choices for '$tag'"
            }
            require(ExerciseEngine.blankRange(texts.getValue(tag), list.first()) != null) {
                "$path: $id cloze answer for '$tag' is not in the sentence"
            }
        }

        val poolId = manifest.levelPools[level] ?: category.poolId
        return Phrase(
            id, category, level, frequency, poolId, texts, readings, notes, grammars, manifest.meaningLanguage,
            overrides, wrong, wrongReadings, leadIns, leadInReadings, clozes, readingAlternatives = alternatives,
            meaningDistractors = meaningDistractors.orEmpty()
        )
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

    private fun readStringListMap(reader: JsonReader, path: String): Map<String, List<String>> {
        val map = LinkedHashMap<String, List<String>>()
        reader.beginObject()
        while (reader.hasNext()) {
            val key = reader.nextName()
            val list = readArray(reader) { reader.strictString() }
            require(map.put(key, list) == null) { "$path: duplicate key '$key'" }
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
