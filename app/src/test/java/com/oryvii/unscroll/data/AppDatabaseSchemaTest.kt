package com.oryvii.unscroll.data

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Cơ sở dữ liệu cũng được dịch vụ theo dõi giới hạn mở: một migration sai làm dịch vụ ném lỗi ngay
 * khi mở DB, kéo theo việc ngừng thực thi mọi giới hạn. Các test này so migration với schema do Room xuất ra.
 */
class AppDatabaseSchemaTest {
    private val schemaDir = File("schemas/com.oryvii.unscroll.data.AppDatabase")

    private fun schema(version: Int): JsonObject =
        JsonParser.parseReader(File(schemaDir, "$version.json").reader()).asJsonObject.getAsJsonObject("database")

    private fun createSql(database: JsonObject, table: String): String =
        database.getAsJsonArray("entities")
            .map { it.asJsonObject }
            .single { it.get("tableName").asString == table }
            .get("createSql").asString
            .replace("\${TABLE_NAME}", table)

    @Test
    fun phraseProgressMigrationCreatesExactlyWhatRoomExpects() {
        // Version 12 created the table; version 13 only converted values, so both layouts must match.
        listOf(12, 13).forEach { version ->
            assertEquals("v$version", createSql(schema(version), "phrase_progress"), AppDatabase.PHRASE_PROGRESS_CREATE_SQL)
        }
    }

    @Test
    fun migrationChainReachesTheCurrentVersionWithoutGaps() {
        val steps = AppDatabase.migrations().sortedBy { it.startVersion }
        assertEquals(7, steps.first().startVersion)
        steps.zipWithNext().forEach { (a, b) -> assertEquals("gap after ${a.endVersion}", a.endVersion, b.startVersion) }
        steps.forEach { assertEquals(it.startVersion + 1, it.endVersion) }

        val current = steps.last().endVersion
        assertEquals(current, schema(current).get("version").asInt)
        assertFalse("a newer schema exists than the last migration", File(schemaDir, "${current + 1}.json").exists())
    }

    @Test
    fun theCurrentSchemaOnlyHasTheTablesTheAppKnows() {
        val tables = schema(13).getAsJsonArray("entities").map { it.asJsonObject.get("tableName").asString }.toSet()
        assertEquals(setOf("app_limits", "phrase_progress"), tables)
        assertTrue(createSql(schema(11), "english_progress").startsWith("CREATE TABLE"))
    }

    @Test
    fun currentSchemaIsFrozenUntilTheVersionIsBumped() {
        // KSP rewrites the exported JSON on every build, so a changed entity would pass every other unit test
        // and crash installed apps ("Room cannot verify the data integrity"). When this fails, raise the
        // database version, add a migration and only then update this hash.
        assertEquals("201c1a2bab2f0015f7c2f5030eaf3892", schema(13).get("identityHash").asString)
    }
}
