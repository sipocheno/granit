package ru.granit.diary.core.storage.db

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DiaryDatabaseMigrationTest {

    @Test
    fun `exported DiaryDatabase schema v1 exists and contains portal cache with indices`() {
        val dir = File("schemas/ru.granit.diary.core.storage.db.DiaryDatabase")
        assertTrue(dir.isDirectory, "Schemas directory not found: ${dir.absolutePath}")
        val files = dir.listFiles()?.map { it.name }.orEmpty().sorted()
        assertEquals(listOf("1.json"), files, "Only schema 1.json should exist while DB stays at v1")
        val schema1 = File(dir, "1.json").readText()
        assertTrue("providerId" in schema1, "DiaryDatabase v1 should include providerId")
        assertTrue("isCancelled" in schema1, "DiaryDatabase v1 should include isCancelled")
        assertTrue("teachers" in schema1, "DiaryDatabase v1 should include teachers")
        assertTrue("index_lessons_studentId_dateEpochDay" in schema1, "DiaryDatabase v1 should index lessons")
        assertTrue("index_grades_studentId_periodId" in schema1, "DiaryDatabase v1 should index grades")
    }

    @Test
    fun `exported UserDatabase schema v1 exists and contains user-owned tables`() {
        val dir = File("schemas/ru.granit.diary.core.storage.db.UserDatabase")
        assertTrue(dir.isDirectory, "UserDatabase schemas directory not found: ${dir.absolutePath}")
        val files = dir.listFiles()?.map { it.name }.orEmpty().sorted()
        assertEquals(listOf("1.json"), files, "Only schema 1.json should exist while UserDatabase stays at v1")
        val schema1 = File(dir, "1.json").readText()
        assertTrue("reminderAtEpochMillis" in schema1, "UserDatabase v1 should include reminderAtEpochMillis")
        assertTrue("grade_weight_overrides" in schema1, "UserDatabase v1 should include grade_weight_overrides")
        assertTrue("homework_checks" in schema1, "UserDatabase v1 should include homework_checks")
        assertTrue("personal_homeworks" in schema1, "UserDatabase v1 should include personal_homeworks")
        assertTrue("personal_attachments" in schema1, "UserDatabase v1 should include personal_attachments")
        assertTrue("schedule_changes" in schema1, "UserDatabase v1 should include schedule_changes")
        assertTrue("bell_profile_dates" in schema1, "UserDatabase v1 should include bell_profile_dates")
    }
}
