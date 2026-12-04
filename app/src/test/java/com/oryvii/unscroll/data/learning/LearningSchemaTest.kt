package com.oryvii.unscroll.data.learning

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The JSON Schemas in `app/learning-schema/` are the written specification of the content files. These
 * tests keep them true: the real files must satisfy them, and a broken file must fail them (and, where
 * the parser enforces the same rule, fail the parser too).
 */
class LearningSchemaTest {
    private val assets = File("src/main/assets/learning")
    private val manifestSchema = schema("manifest.schema.json")
    private val phrasesSchema = schema("phrases.schema.json")

    private fun read(file: File): JsonElement = file.reader(Charsets.UTF_8).use { JsonParser.parseReader(it) }
    private fun schema(name: String) = JsonSchemaLite(read(File("learning-schema/$name")).asJsonObject)

    private val languageDirs: List<File>
        get() = File(assets, "phrases").listFiles { file -> file.isDirectory }!!.sortedBy { it.name }

    private val phraseFiles: List<File>
        get() = languageDirs.flatMap { dir ->
            dir.listFiles { file -> file.extension == "json" }!!.sortedBy { it.name }
        }

    private fun firstPhrase(): JsonObject = read(phraseFiles.first()).asJsonArray[0].asJsonObject

    @Test
    fun theManifestFollowsItsSchema() {
        assertEquals(emptyList<String>(), manifestSchema.validate(read(File(assets, "manifest.json"))))
    }

    @Test
    fun everyPhraseFileFollowsItsSchema() {
        assertTrue(phraseFiles.isNotEmpty())
        phraseFiles.forEach { file ->
            assertEquals("${file.parentFile!!.name}/${file.name}", emptyList<String>(), phrasesSchema.validate(read(file)))
        }
    }

    @Test
    fun manifestCategoriesAndPhraseFilesMatchOneToOnePerLanguage() {
        val expectedLanguages = TestCatalog.full.languages.map { it.tag }.toSet()
        assertEquals(expectedLanguages, languageDirs.map { it.name }.toSet())
        languageDirs.forEach { dir ->
            // A category that names its languages (the word cards) has a file only for those.
            val expectedCategories = TestCatalog.full.categories.filter { it.covers(dir.name) }.map { it.id }.toSet()
            val files = dir.listFiles { file -> file.extension == "json" }!!.map { it.nameWithoutExtension }.toSet()
            assertEquals(dir.name, expectedCategories, files)
        }
    }

    @Test
    fun theSchemasRejectBrokenPhrases() {
        val tag = TestCatalog.catalog.languages.first().tag
        fun problems(change: (JsonObject) -> Unit): List<String> {
            val copy = firstPhrase().deepCopy()
            change(copy)
            return phrasesSchema.validate(JsonArray().apply { add(copy) })
        }
        assertEquals(emptyList<String>(), problems { })
        assertTrue(problems { it.addProperty("structure", "x") }.isNotEmpty())
        assertTrue(problems { it.remove("note") }.isNotEmpty())
        assertTrue(problems { it.remove("grammar") }.isNotEmpty())
        assertTrue(problems { it.remove("text") }.isNotEmpty())
        assertTrue(problems { it.addProperty("level", "Z9") }.isNotEmpty())
        assertTrue(problems { it.addProperty("frequency", 9) }.isNotEmpty())
        assertTrue(problems { it.addProperty("frequency", 2.5) }.isNotEmpty())
        assertTrue(problems { it.addProperty("id", "Bad Id") }.isNotEmpty())
        assertTrue(problems { it.getAsJsonObject("text").addProperty("EN-us", "x") }.isNotEmpty())
        assertTrue(problems { it.getAsJsonObject("text").addProperty(tag, "") }.isNotEmpty())
        assertTrue(problems { it.add("note", JsonObject()) }.isNotEmpty())
        assertTrue(problems { it.getAsJsonObject("note").addProperty("zz", "second note") }.isNotEmpty())
        assertTrue(phrasesSchema.validate(JsonArray()).isNotEmpty())
    }

    @Test
    fun theSchemaAndTheParserRejectTheSameMistakes() {
        val mutations: Map<String, (JsonObject) -> Unit> = mapOf(
            "unknown field" to { it.addProperty("structure", "x") },
            "no note" to { it.remove("note") },
            "no grammar" to { it.remove("grammar") },
            "no text" to { it.remove("text") },
            "bad level" to { it.addProperty("level", "Z9") },
            "frequency too high" to { it.addProperty("frequency", 9) },
            "fractional frequency" to { it.addProperty("frequency", 2.5) },
            "empty text" to { it.getAsJsonObject("text").addProperty(TestCatalog.catalog.languages.first().tag, "") }
        )
        val file = phraseFiles.first()
        val relativePath = "phrases/${file.parentFile!!.name}/${file.name}"
        mutations.forEach { (name, change) ->
            val phrases = read(file).asJsonArray
            change(phrases[0].asJsonObject)
            assertTrue("schema should reject: $name", phrasesSchema.validate(phrases).isNotEmpty())
            assertThrows("parser should reject: $name", Exception::class.java) {
                PhraseCatalog.parse { path ->
                    if (path == relativePath) phrases.toString().byteInputStream()
                    else File(assets, path).inputStream()
                }
            }
        }
    }

    @Test
    fun theManifestSchemaRejectsBrokenManifests() {
        fun problems(change: (JsonObject) -> Unit): List<String> {
            val copy = read(File(assets, "manifest.json")).asJsonObject.deepCopy()
            change(copy)
            return manifestSchema.validate(copy)
        }
        assertEquals(emptyList<String>(), problems { })
        assertTrue(problems { it.remove("languages") }.isNotEmpty())
        assertTrue(problems { it.addProperty("surprise", 1) }.isNotEmpty())
        assertTrue(problems { it.addProperty("formatVersion", 2) }.isNotEmpty())
        assertTrue(problems { it.addProperty("meaningLanguage", "VI") }.isNotEmpty())
        assertTrue(problems { it.getAsJsonArray("languages")[0].asJsonObject.remove("speech") }.isNotEmpty())
        assertTrue(problems { it.getAsJsonArray("pools")[0].asJsonObject.addProperty("weight", 0) }.isNotEmpty())
        assertTrue(problems { it.getAsJsonArray("categories")[0].asJsonObject.getAsJsonObject("title").remove("en") }.isNotEmpty())
        assertTrue(problems { it.getAsJsonArray("categories")[0].asJsonObject.getAsJsonObject("title").addProperty("English", "x") }.isNotEmpty())
        assertTrue(problems { it.getAsJsonArray("categories")[0].asJsonObject.addProperty("advanced", "true") }.isNotEmpty())
        assertTrue(problems { it.getAsJsonObject("levelPools").addProperty("D1", "common") }.isNotEmpty())
    }
}
