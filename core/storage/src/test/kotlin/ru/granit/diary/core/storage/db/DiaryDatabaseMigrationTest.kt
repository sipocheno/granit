package ru.granit.diary.core.storage.db

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DiaryDatabaseMigrationTest {

    @Test
    fun `exported Room schema v1 exists and contains latest columns`() {
        val dir = File("schemas/ru.granit.diary.core.storage.db.DiaryDatabase")
        assertTrue(dir.isDirectory, "Schemas directory not found: ${dir.absolutePath}")
        val files = dir.listFiles()?.map { it.name }.orEmpty().sorted()
        assertEquals(listOf("1.json"), files, "Only schema 1.json should exist while DB stays at v1")
        val schema1 = File(dir, "1.json").readText()
        assertTrue("reminderAtEpochMillis" in schema1, "Schema 1 should include reminderAtEpochMillis")
        assertTrue("isCancelled" in schema1, "Schema 1 should include isCancelled")
        assertTrue("grade_weight_overrides" in schema1, "Schema 1 should include grade_weight_overrides")
        assertTrue("teachers" in schema1, "Schema 1 should include teachers")
    }
}
