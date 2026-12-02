package com.oryvii.unscroll.data.learning

import android.content.Context
import androidx.compose.runtime.Immutable
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/** Where the sentences of a break come from: the built-in ones, or the ones the learner added. */
enum class LearningSource { SAMPLES, MINE }

/**
 * A sentence the learner added. It uses the same field names as an entry of `phrases/<category>.json` (see
 * `app/learning-schema/phrases.schema.json`), for one study language only:
 * required are [language] (its BCP 47 tag), [text] (the sentence) and [meaning] (the same in the learner's language);
 * optional are [reading] (for example pinyin), [grammar] (the formula, such as `S + V + O`) and [note].
 * Everything else an entry has (level, frequency, the other languages) gets a fixed default, because a custom sentence
 * is studied in its own language and every one of them is shown.
 */
@Immutable
data class CustomPhrase(
    val id: String,
    val language: String,
    val text: String,
    val meaning: String,
    val reading: String = "",
    val grammar: String = "",
    val note: String = ""
) {
    /** The reasons the sentence cannot be saved; empty when it is valid. */
    fun problems(languages: List<StudyLanguage>): List<Problem> = buildList {
        val study = languages.firstOrNull { it.tag == language }
        if (study == null) add(Problem.LANGUAGE)
        if (text.isBlank()) add(Problem.TEXT)
        if (meaning.isBlank()) add(Problem.MEANING)
        // A language with a reading system may leave the reading empty, but a reading must not be only spaces or too long.
        if (reading.length > MAX_LENGTH || grammar.length > MAX_LENGTH || note.length > MAX_LENGTH ||
            text.length > MAX_LENGTH || meaning.length > MAX_LENGTH
        ) add(Problem.TOO_LONG)
    }

    enum class Problem { LANGUAGE, TEXT, MEANING, TOO_LONG }

    companion object {
        const val MAX_LENGTH = 300
        const val ID_PREFIX = "my"
        const val CATEGORY_ID = "custom"
    }
}

/**
 * The learner's own sentences, kept in one JSON file in the app's private storage as an array of entries shaped like
 * the entries of the built-in phrase files, so the format is the one already documented. Reading is lenient (a damaged
 * entry is skipped, a damaged file is empty) because the break screen must never fail on what the learner typed.
 */
class CustomPhraseStore(
    private val file: File,
    /** BCP 47 tag of the learner's own language: the key of the meaning in an entry's `text` (the catalog's `meaningLanguage`). */
    private val meaningTag: String,
    private val clock: () -> Long = System::currentTimeMillis
) {
    constructor(context: Context, meaningTag: String) : this(File(context.applicationContext.filesDir, FILE_NAME), meaningTag)

    @Synchronized
    fun read(): List<CustomPhrase> {
        if (!file.isFile) return emptyList()
        return try {
            JsonReader(file.bufferedReader()).use { reader ->
                val result = mutableListOf<CustomPhrase>()
                reader.beginArray()
                while (reader.hasNext()) readEntry(reader)?.let { result += it }
                reader.endArray()
                result
            }
        } catch (error: Exception) {
            emptyList()
        }
    }

    /** Adds a sentence with a fresh id and returns it. */
    @Synchronized
    fun add(phrase: CustomPhrase): CustomPhrase {
        val current = read()
        // The id is a number that only grows. The highest number ever issued is kept apart from the list, so an id of a
        // removed sentence is never given again (progress is saved by id), even if the clock goes back.
        val next = maxOf(clock(), lastIssued() + 1, (current.maxOfOrNull { it.idNumber() } ?: 0L) + 1)
        val added = phrase.copy(id = "${CustomPhrase.ID_PREFIX}_$next")
        write(current + added)
        File(file.parentFile, file.name + ".last").writeText(next.toString())
        revisionCounter.incrementAndGet()
        return added
    }

    private fun lastIssued(): Long = try {
        File(file.parentFile, file.name + ".last").readText().trim().toLong()
    } catch (error: Exception) {
        0L
    }

    @Synchronized
    fun remove(id: String) {
        val current = read()
        if (current.any { it.id == id }) {
            write(current.filterNot { it.id == id })
            revisionCounter.incrementAndGet()
        }
    }

    private fun CustomPhrase.idNumber(): Long = id.substringAfter('_', "").toLongOrNull() ?: 0L

    private fun write(phrases: List<CustomPhrase>) {
        val temp = File(file.parentFile, file.name + ".tmp")
        JsonWriter(temp.bufferedWriter()).use { w ->
            w.setIndent("  ")
            w.beginArray()
            phrases.forEach { p ->
                w.beginObject()
                w.name("id").value(p.id)
                w.name("text").beginObject().name(p.language).value(p.text).name(meaningTag).value(p.meaning).endObject()
                if (p.reading.isNotBlank()) w.name("reading").beginObject().name(p.language).value(p.reading).endObject()
                if (p.grammar.isNotBlank()) w.name("grammar").beginObject().name(p.language).value(p.grammar).endObject()
                if (p.note.isNotBlank()) w.name("note").beginObject().name(meaningTag).value(p.note).endObject()
                w.endObject()
            }
            w.endArray()
        }
        // Replace the file in one step, so a crash while writing never leaves half a list.
        check(temp.renameTo(file) || (file.delete() && temp.renameTo(file))) { "Could not save the custom sentences" }
    }

    private fun readEntry(reader: JsonReader): CustomPhrase? {
        var id: String? = null
        var language: String? = null
        var text = ""
        var meaning = ""
        var reading = ""
        var grammar = ""
        var note = ""
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "id" -> id = reader.stringOrNull()
                "text" -> forEachString(reader) { key, value -> if (key == meaningTag) meaning = value else { language = key; text = value } }
                "reading" -> forEachString(reader) { _, value -> reading = value }
                "grammar" -> forEachString(reader) { _, value -> grammar = value }
                "note" -> forEachString(reader) { _, value -> note = value }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        val tag = language
        if (id.isNullOrBlank() || tag == null || text.isBlank() || meaning.isBlank()) return null
        return CustomPhrase(id, tag, text, meaning, reading, grammar, note)
    }

    private fun forEachString(reader: JsonReader, action: (key: String, value: String) -> Unit) {
        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
            reader.skipValue()
            return
        }
        reader.beginObject()
        while (reader.hasNext()) {
            val key = reader.nextName()
            reader.stringOrNull()?.let { action(key, it) }
        }
        reader.endObject()
    }

    private fun JsonReader.stringOrNull(): String? =
        if (peek() == JsonToken.STRING) nextString() else { skipValue(); null }

    companion object {
        private const val FILE_NAME = "learning_custom_phrases.json"
        private val revisionCounter = AtomicLong(0L)

        /** Monotonic counter bumped whenever custom sentences change on disk, for O(1) cache validation. */
        fun revision(): Long = revisionCounter.get()
    }
}

/** Turns the learner's sentences into [Phrase]s of the catalog: they join the category "custom" and fill the optional parts with nothing. */
internal object CustomPhrases {
    const val DEFAULT_FREQUENCY = 3

    /** [title] is the name of the category in the app's language (a string resource, so the code names no words). */
    fun category(base: Catalog, title: String): Category = Category(
        CustomPhrase.CATEGORY_ID,
        CustomPhrase.ID_PREFIX,
        base.pools.first().id,
        mapOf(Category.FALLBACK_UI_LANGUAGE to title)
    )

    fun merge(base: Catalog, custom: List<CustomPhrase>, categoryTitle: String): Catalog {
        val category = category(base, categoryTitle)
        val phrases = custom.mapNotNull { entry ->
            val language = base.language(entry.language) ?: return@mapNotNull null
            // A custom id never collides with a built-in one: its prefix is not a built-in category prefix.
            if (base.phrase(entry.id) != null) return@mapNotNull null
            Phrase(
                id = entry.id,
                category = category,
                level = language.levels.firstOrNull() ?: Level.A1,
                frequency = DEFAULT_FREQUENCY,
                poolId = category.poolId,
                texts = mapOf(language.tag to entry.text, base.meaningLanguage to entry.meaning),
                readings = if (entry.reading.isNotBlank()) mapOf(language.tag to entry.reading) else emptyMap(),
                notes = if (entry.note.isNotBlank()) mapOf(base.meaningLanguage to entry.note) else emptyMap(),
                grammars = if (entry.grammar.isNotBlank()) mapOf(language.tag to entry.grammar) else emptyMap(),
                meaningTag = base.meaningLanguage,
                isCustom = true
            )
        }
        return base.withCustom(category, phrases)
    }
}
