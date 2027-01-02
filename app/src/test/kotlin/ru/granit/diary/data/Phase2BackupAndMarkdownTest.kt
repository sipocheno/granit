package ru.granit.diary.data

import java.io.File
import ru.granit.diary.core.storage.db.entity.SyncMetaEntity
import java.time.LocalTime
import ru.granit.diary.core.model.entity.Lesson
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
    fun syncErrorsAreScopedAndSessionExpiryHasPriority() {
        val rows = listOf(
            SyncMetaEntity("teachers:a", 3, 3, null),
            SyncMetaEntity("week:a:1", 1, 2, "NETWORK_UNAVAILABLE"),
            SyncMetaEntity("grades:b:1", null, 1, "SESSION_EXPIRED"),
        )
        val status = aggregateSyncMeta(rows, "a")
        assertEquals("NETWORK_UNAVAILABLE", status.lastErrorType)
        assertEquals(3L, status.lastSuccessEpochMillis)
        assertEquals("SESSION_EXPIRED", aggregateSyncMeta(rows, "b").lastErrorType)
        assertEquals("SESSION_EXPIRED", aggregateSyncMeta(rows + rows.last().copy(key = "grades:a:1"), "a").lastErrorType)
    }

    @Test
    fun parallelLessonsAreComparedIndividually() {
        val lesson = Lesson("a", AppClock.today.value, 1, LocalTime.NOON, LocalTime.NOON, "1", "Математика")
        val parallel = lesson.copy(id = "b", subjectId = "2", subjectName = "Физика")
        val changes = detectScheduleChanges(listOf(lesson, parallel), listOf(lesson.copy(room = "1")))
        assertEquals(listOf("a", "b"), changes.map { it.lessonId })
        assertTrue(changes.last().description.contains("удалён"))
        assertTrue(detectScheduleChanges(listOf(lesson, parallel), listOf(parallel, lesson)).isEmpty())
    }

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
    fun markdownPreservesHeadingsSeparatorsAndReminders() {
        val text = "## Тема\n---\n> Напоминание: пример\n<!-- granit-reminder:12000 -->\n\\строка"
        val note = LessonNoteEntity("l1", text, 1_000L, 9_000L)
        val parsed = NotesMarkdownExporter.parseMarkdown(NotesMarkdownExporter.buildMarkdown(mapOf("l1" to note)))
        assertEquals(text, parsed.single().text)
        assertEquals(9_000L, parsed.single().reminderAtEpochMillis)
    }

    @Test
    fun backupRequiresOwnerAndValidDates() {
        val json = Json { encodeDefaults = true }
        val payload = GranitBackupPayload(studentId = "a", providerId = "test")
        assertEquals(payload, DiaryBackupManager.decode(json.encodeToString(payload)))
        assertTrue(runCatching { DiaryBackupManager.decode("{}") }.isFailure)
        val duplicate = BackupDayNoteItem(1, "Заметка", 1)
        val repeated = payload.copy(dayNotes = listOf(duplicate, duplicate))
        assertTrue(runCatching { DiaryBackupManager.decode(json.encodeToString(repeated)) }.isFailure)
        val broken = payload.copy(dayNotes = listOf(BackupDayNoteItem(Long.MAX_VALUE, "Заметка", 1)))
        assertTrue(runCatching { DiaryBackupManager.decode(json.encodeToString(broken)) }.isFailure)
    }

    @Test
    fun crashReportExcludesExceptionMessages() {
        val error = IllegalStateException("private-test-value", IllegalArgumentException("private-cause"))
        val report = CrashReporter.safeStack(error)
        assertTrue("IllegalStateException" in report && "IllegalArgumentException" in report)
        assertTrue("private-" !in report)
    }

    @Test
    fun zipSlipTargetProtection() {
        val tmpRoot = Files.createTempDirectory("granit-zip-test").toFile()
        try {
            val safe = BackupZipHelper.isSafeZipEntryTarget(tmpRoot, "photos/abc.jpg")
            assertNotNull(safe)
            assertEquals("abc.jpg", safe.name)
            assertTrue(safe.canonicalPath.startsWith(tmpRoot.canonicalPath + File.separator))

            assertNull(BackupZipHelper.isSafeZipEntryTarget(tmpRoot, "photos/../../evil.jpg"))
            assertNull(BackupZipHelper.isSafeZipEntryTarget(tmpRoot, "photos/evil.sh"))
            assertNull(BackupZipHelper.isSafeZipEntryTarget(tmpRoot, "../outside.txt"))
            assertNull(BackupZipHelper.isSafeZipEntryTarget(tmpRoot, "photos/.."))
        } finally {
            tmpRoot.deleteRecursively()
        }
    }

    @Test
    fun backupPayloadV4RoundTripPreservesAllUserSettingsAndTypedNotes() {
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
        val entry = ReleaseNotes.forVersion("0.1.11")
        assertEquals("0.1.11", entry.version)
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

    @Test
    fun collectExistingZipPhotosSkipsMissingFileAndUpdatesManifest() {
        val tmpRoot = Files.createTempDirectory("granit-zip-missing").toFile()
        try {
            val present = File(tmpRoot, "keep_1.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val json = Json { encodeDefaults = true }
            val payload = GranitBackupPayload(
                studentId = "a",
                providerId = "spb",
                photos = listOf(
                    BackupPhoto("p1", "homework", "h1", present.name, "keep.jpg", 1L),
                    BackupPhoto("p2", "homework", "h2", "gone_2.jpg", "gone.jpg", 2L),
                ),
            )
            val (effectiveJson, files) = BackupZipHelper.collectExistingZipPhotos(
                json.encodeToString(payload),
                tmpRoot,
            )
            assertEquals(listOf("keep_1.jpg"), files.map { it.name })
            assertEquals(listOf("keep_1.jpg"), DiaryBackupManager.decode(effectiveJson).photos.map { it.fileName })
        } finally {
            tmpRoot.deleteRecursively()
        }
    }
}
