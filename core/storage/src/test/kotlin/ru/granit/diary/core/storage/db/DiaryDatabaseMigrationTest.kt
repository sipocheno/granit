package ru.granit.diary.core.storage.db

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
    fun `exported UserDatabase schemas preserve v1 and scope all v2 tables by owner`() {
        val dir = File("schemas/ru.granit.diary.core.storage.db.UserDatabase")
        assertTrue(dir.isDirectory, "UserDatabase schemas directory not found: ${dir.absolutePath}")
        val files = dir.listFiles()?.map { it.name }.orEmpty().sorted()
        assertEquals(listOf("1.json", "2.json"), files)
        val schema1 = File(dir, "1.json").readText()
        assertTrue("reminderAtEpochMillis" in schema1, "UserDatabase v1 should include reminderAtEpochMillis")
        assertTrue("grade_weight_overrides" in schema1, "UserDatabase v1 should include grade_weight_overrides")
        assertTrue("homework_checks" in schema1, "UserDatabase v1 should include homework_checks")
        assertTrue("personal_homeworks" in schema1, "UserDatabase v1 should include personal_homeworks")
        assertTrue("personal_attachments" in schema1, "UserDatabase v1 should include personal_attachments")
        assertTrue("schedule_changes" in schema1, "UserDatabase v1 should include schedule_changes")
        assertTrue("bell_profile_dates" in schema1, "UserDatabase v1 should include bell_profile_dates")

        val schema2 = File(dir, "2.json").readText()
        val database = Json.parseToJsonElement(schema2).jsonObject.getValue("database").jsonObject
        assertEquals("2", database.getValue("version").jsonPrimitive.content)
        val tables = database.getValue("entities").jsonArray.map { it.jsonObject }
        assertEquals(9, tables.size)
        for (table in tables) {
            val key = table.getValue("primaryKey").jsonObject.getValue("columnNames").jsonArray
                .map { it.jsonPrimitive.content }
            assertEquals(listOf("portalId", "studentId"), key.take(2))
            val name = table.getValue("tableName").jsonPrimitive.content
            val fields = table.getValue("fields").jsonArray.associateBy {
                it.jsonObject.getValue("columnName").jsonPrimitive.content
            }
            if (name in setOf("lesson_notes", "grade_notes", "grade_weight_overrides")) {
                for (field in listOf("dateEpochDay", "subjectId", "subjectName")) {
                    assertTrue(fields.getValue(field).jsonObject["notNull"]?.jsonPrimitive?.content != "true")
                }
            }
            if (name == "grade_notes") assertTrue("rawValue" in fields)
            if (name in setOf("personal_homeworks", "bell_profile_dates")) {
                assertTrue("updatedAtEpochMillis" in fields)
            }
            if (name == "homework_checks") {
                assertEquals(listOf("portalId", "studentId", "homeworkKind", "homeworkId"), key)
            }
        }
        for (index in listOf(
            "personal_homeworks_portalId_studentId_dateEpochDay",
            "personal_homeworks_portalId_studentId_seriesId",
            "lesson_notes_portalId_studentId_reminderAtEpochMillis",
            "personal_attachments_portalId_studentId_ownerKind_ownerId",
            "schedule_changes_portalId_studentId_detectedAtEpochMillis",
            "schedule_changes_portalId_studentId_isRead",
        )) {
            assertTrue("index_$index" in schema2)
        }
    }
}
