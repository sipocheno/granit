package ru.granit.diary.core.storage.db

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DiaryDatabaseMigrationTest {

    @Test
    fun `migration chain covers versions 1 through 5`() {
        assertEquals(1, DiaryDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, DiaryDatabase.MIGRATION_1_2.endVersion)
        assertEquals(2, DiaryDatabase.MIGRATION_2_3.startVersion)
        assertEquals(3, DiaryDatabase.MIGRATION_2_3.endVersion)
        assertEquals(3, DiaryDatabase.MIGRATION_3_4.startVersion)
        assertEquals(4, DiaryDatabase.MIGRATION_3_4.endVersion)
        assertEquals(4, DiaryDatabase.MIGRATION_4_5.startVersion)
        assertEquals(5, DiaryDatabase.MIGRATION_4_5.endVersion)
    }

    @Test
    fun `exported Room schemas exist for versions 1 through 5`() {
        val dir = File("schemas/ru.granit.diary.core.storage.db.DiaryDatabase")
        assertTrue(dir.isDirectory, "Schemas directory not found: ${dir.absolutePath}")
        (1..5).forEach { v ->
            assertTrue(File(dir, "$v.json").exists(), "Missing schema $v.json")
        }
        val schema5 = File(dir, "5.json").readText()
        assertTrue("reminderAtEpochMillis" in schema5, "Schema 5 should include reminderAtEpochMillis")
    }
}
