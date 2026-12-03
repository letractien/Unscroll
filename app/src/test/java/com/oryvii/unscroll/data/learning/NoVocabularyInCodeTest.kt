package com.oryvii.unscroll.data.learning

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Enforces the project rule that vocabulary lives in data files, never in Kotlin: no sentence, no
 * meaning, no note and no category title of the learning content may appear in any source file, and
 * the characters of the languages being taught (Han, Kana, Hangul) may not appear in Kotlin at all,
 * not even in comments or tests. Rule data for the tests lives in `src/test/resources`.
 */
class NoVocabularyInCodeTest {
    private val sourceRoots = listOf("src/main/java", "src/test/java", "src/androidTest/java")

    /** Resource files: UI strings may be translated, but they must not carry learning content. */
    private val resourceFiles: List<File> = File("src/main/res").takeIf { it.isDirectory }
        ?.walkTopDown()?.filter { it.isFile && it.extension == "xml" && it.parentFile?.name?.startsWith("values") == true }?.toList()
        ?: emptyList()

    private val kotlinFiles: List<File> = sourceRoots
        .map { File(it) }
        .filter { it.isDirectory }
        .flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }

    @Test
    fun theScanActuallyFindsTheSourceFiles() {
        assertTrue("only ${kotlinFiles.size} Kotlin files found", kotlinFiles.size > 50)
        assertTrue(kotlinFiles.any { it.name == "NoVocabularyInCodeTest.kt" })
    }

    @Test
    fun noKotlinFileContainsCharactersOfTheTaughtScripts() {
        val scripts = setOf(
            Character.UnicodeScript.HAN,
            Character.UnicodeScript.HIRAGANA,
            Character.UnicodeScript.KATAKANA,
            Character.UnicodeScript.HANGUL
        )
        val hits = kotlinFiles.flatMap { file ->
            file.readLines(Charsets.UTF_8).mapIndexedNotNull { index, line ->
                // Escapes written as backslash-u plus four hex digits would otherwise hide a character.
                decodeUnicodeEscapes(line).firstOrNull { Character.UnicodeScript.of(it.code) in scripts }
                    ?.let { "${file.path}:${index + 1}" }
            }
        }
        assertTrue("Characters of a taught script found in code (move them to a data file):\n" + hits.joinToString("\n"), hits.isEmpty())
    }

    @Test
    fun noContentTextAppearsInKotlin() {
        val catalog = TestCatalog.catalog
        val titleLanguages = listOf(Category.FALLBACK_UI_LANGUAGE, catalog.meaningLanguage)
        val needles = catalog.phrases.flatMap { phrase ->
            catalog.languages.flatMap { listOfNotNull(phrase.text(it), phrase.reading(it)) } + phrase.meaning + phrase.note
        } + catalog.categories.flatMap { category -> titleLanguages.map { category.title(it) } }
        val significant = needles.filter { it.length >= MIN_NEEDLE_LENGTH }.toSet()
        assertTrue("suspiciously few texts to look for: ${significant.size}", significant.size > 250)

        val hits = (kotlinFiles + resourceFiles).flatMap { file ->
            val text = decodeUnicodeEscapes(file.readText(Charsets.UTF_8))
            significant.filter { text.contains(it) }.map { "${file.path} contains: $it" }
        }
        assertTrue("Content text found in code (it belongs in assets/learning):\n" + hits.joinToString("\n"), hits.isEmpty())
    }

    @Test
    fun theEscapeDecoderRevealsHiddenCharacters() {
        val hidden = decodeUnicodeEscapes("\\" + "u7E41")
        assertTrue(Character.UnicodeScript.of(hidden.first().code) == Character.UnicodeScript.HAN)
        assertTrue(decodeUnicodeEscapes("plain text") == "plain text")
        assertTrue(resourceFiles.any { it.name == "strings.xml" })
    }

    private fun decodeUnicodeEscapes(text: String): String =
        Regex("\\\\u([0-9A-Fa-f]{4})").replace(text) { it.groupValues[1].toInt(16).toChar().toString() }

    private companion object {
        /** Shorter texts would match ordinary identifiers and comments by accident. */
        const val MIN_NEEDLE_LENGTH = 8
    }
}
