package ru.granit.diary.data

import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import ru.granit.diary.core.storage.db.entity.LessonNoteEntity

class Phase2BackupAndMarkdownTest {

    @Test
    fun markdownExportImportRoundTrip() {
        val original = mapOf(
            "lesson-1" to LessonNoteEntity("lesson-1", "Повторить § 14\nВзять циркуль", 1_000L, null),
            "lesson-2" to LessonNoteEntity("lesson-2", "Подготовить доклад", 2_000L, 9_000L),
        )
        val md = NotesMarkdownExporter.buildMarkdown(original)
        val parsed = NotesMarkdownExporter.parseMarkdown(md, nowEpochMillis = 5_000L)
        assertEquals(2, parsed.size)
        val byId = parsed.associateBy { it.lessonId }
        assertEquals("Повторить § 14\nВзять циркуль", byId["lesson-1"]?.text)
        assertEquals("Подготовить доклад", byId["lesson-2"]?.text)
    }

    @Test
    fun zipSlipTargetProtection() {
        val tmpRoot = Files.createTempDirectory("granit-zip-test").toFile()
        try {
            val safe = BackupZipHelper.isSafeZipEntryTarget(tmpRoot, "photos/abc.jpg")
            assertNotNull(safe)
            assertEquals("abc.jpg", safe.name)
            assertTrue(safe.canonicalPath.startsWith(tmpRoot.canonicalPath + File.separator))

            val traversal = BackupZipHelper.isSafeZipEntryTarget(tmpRoot, "photos/../../evil.sh")
            assertNotNull(traversal)
            assertEquals("evil.sh", traversal.name)
            assertTrue(traversal.canonicalPath.startsWith(tmpRoot.canonicalPath + File.separator))

            assertNull(BackupZipHelper.isSafeZipEntryTarget(tmpRoot, "../outside.txt"))
            assertNull(BackupZipHelper.isSafeZipEntryTarget(tmpRoot, "photos/.."))
        } finally {
            tmpRoot.deleteRecursively()
        }
    }

    @Test
    fun backupPayloadV3RoundTripPreservesAllUserSettingsAndTypedNotes() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val payload = GranitBackupPayload(
            personalHomeworks = listOf(
                BackupPersonalHwItem(
                    id = "p-1",
                    subjectId = "math",
                    subjectName = "Алгебра",
                    dateEpochDay = 20_000L,
                    text = "Повторить формулы",
                    createdAt = 1234L,
                    isInProgress = true,
                    isHighPriority = true,
                    seriesId = "series-42",
                ),
            ),
            dayNotes = listOf(BackupDayNoteItem(20_000L, "Поход в музей", 5678L)),
            gradeNotes = listOf(BackupGradeNoteItem("g-1", "Забыл тетрадь", 9012L)),
            bellProfileDates = listOf(BackupBellProfileDateItem(20_000L, "short")),
            prioritySubjects = setOf("math", "phys"),
            subjectNotificationSounds = mapOf("math" to "content://ringtone/1"),
            subjectTargets = mapOf("math" to 5, "phys" to 4),
        )
        val decoded = json.decodeFromString<GranitBackupPayload>(json.encodeToString(payload))
        assertEquals(GranitBackupPayload.CURRENT_SCHEMA_VERSION, decoded.version)
        assertEquals("series-42", decoded.personalHomeworks.single().seriesId)
        assertTrue(decoded.personalHomeworks.single().isInProgress)
        assertTrue(decoded.personalHomeworks.single().isHighPriority)
        assertEquals(listOf(BackupDayNoteItem(20_000L, "Поход в музей", 5678L)), decoded.dayNotes)
        assertEquals(listOf(BackupGradeNoteItem("g-1", "Забыл тетрадь", 9012L)), decoded.gradeNotes)
        assertEquals(listOf(BackupBellProfileDateItem(20_000L, "short")), decoded.bellProfileDates)
        assertEquals(setOf("math", "phys"), decoded.prioritySubjects)
        assertEquals(mapOf("math" to "content://ringtone/1"), decoded.subjectNotificationSounds)
        assertEquals(mapOf("math" to 5, "phys" to 4), decoded.subjectTargets)
    }

    @Test
    fun releaseNotesContainsCurrentVersion() {
        val entry = ReleaseNotes.forVersion("0.1.10")
        assertEquals("0.1.10", entry.version)
        assertTrue(entry.highlights.isNotEmpty())
    }

    @Test
    fun updateCheckerVersionAndSha256Parsing() {
        assertTrue(UpdateChecker.isNewerVersion("v0.2.0", "0.1.6"))
        assertTrue(!UpdateChecker.isNewerVersion("v0.1.6", "0.1.6"))
        val sampleHash = "a".repeat(64)
        assertEquals(sampleHash, UpdateChecker.parseSha256Text("$sampleHash  app-release.apk"))
        assertNull(UpdateChecker.parseSha256Text("not-a-hash"))
    }
}
