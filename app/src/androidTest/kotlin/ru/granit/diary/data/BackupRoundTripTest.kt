package ru.granit.diary.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.granit.diary.core.storage.db.DiaryDatabase
import ru.granit.diary.core.storage.db.UserDatabase
import ru.granit.diary.core.storage.db.entity.LessonNoteEntity
import ru.granit.diary.core.storage.db.entity.PeriodEntity
import ru.granit.diary.core.storage.db.entity.PersonalAttachmentEntity
import ru.granit.diary.core.storage.db.entity.PersonalHomeworkEntity
import ru.granit.diary.core.storage.prefs.UserPreferencesStore

class BackupRoundTripTest {
    @Test
    fun notificationQueueKeepsNewEventsAndSeparatesStudents() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ru.granit.diary.core.storage.prefs.AppStateStore(context)
        val student = java.util.UUID.randomUUID().toString()
        val other = java.util.UUID.randomUUID().toString()
        try {
            store.addPendingNotifications(student, listOf("grade:1", "grade:1"))
            val pending = store.pendingNotifications(student)
            assertEquals(setOf("grade:1"), pending)
            assertTrue(store.pendingNotifications(other).isEmpty())
            store.addPendingNotifications(student, listOf("homework:2"))
            store.clearPendingNotifications(student, pending)
            assertEquals(setOf("homework:2"), store.pendingNotifications(student))
        } finally {
            store.clearPendingNotifications(student, store.pendingNotifications(student))
        }
    }

    @Test
    fun opensPreviousUserDatabaseAndKeepsRecords() = runBlocking<Unit> {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "user-test-${java.util.UUID.randomUUID()}.db"
        val path = context.getDatabasePath(name)
        try {
            context.openOrCreateDatabase(name, 0, null).use { db ->
                instrumentation.context.assets.open("user-v0.1.11.sql").bufferedReader().useLines { lines ->
                    lines.filterNot { it.startsWith("--") }.forEach { db.execSQL(it) }
                }
                db.execSQL("INSERT INTO homework_checks VALUES ('h1', 1, 42)")
                db.execSQL("INSERT INTO day_notes VALUES ('a', 20000, 'Запись', 43)")
                db.version = 1
            }
            val db = Room.databaseBuilder(context, UserDatabase::class.java, path.absolutePath).build()
            try {
                assertTrue(requireNotNull(db.userHomeworkDao().getCheck("h1")).isCompleted)
                assertEquals("Запись", db.dayNoteDao().getAllForStudent("a").single().text)
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun restoresOnlySelectedStudentAndPreservesCurrentData() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val diary = Room.inMemoryDatabaseBuilder(context, DiaryDatabase::class.java).build()
        val source = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java).build()
        val restored = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java).build()
        val prefs = UserPreferencesStore(context)
        val root = File(context.cacheDir, "backup-test").apply { mkdirs() }
        val staging = File(root, "staging").apply { mkdirs() }
        val photos = File(root, "photos").apply { mkdirs() }
        try {
            val period = PeriodEntity("q1", "a", "1", "1", "QUARTER", 1, 2, true)
            diary.periodDao().insertAll(listOf(period, period.copy(studentId = "b")))
            assertEquals(1, diary.periodDao().getPeriods("a").size)
            assertEquals(1, diary.periodDao().getPeriods("b").size)

            val item = PersonalHomeworkEntity("h1", "a", "math", "Математика", 20_000, "Задание", 1)
            source.userHomeworkDao().upsertPersonalHomework(item)
            source.userHomeworkDao().upsertPersonalHomework(item.copy(id = "h2", studentId = "b"))
            val photo = File(root, "sample.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val link = PersonalAttachmentEntity("p1", "homework", "h1", photo.absolutePath, "Фото", 1)
            source.personalAttachmentDao().upsert(link)
            source.personalAttachmentDao().upsert(link.copy(id = "p2", ownerId = "h2"))
            source.lessonNoteDao().upsert(LessonNoteEntity("missing", "Другая запись", 1))
            val json = DiaryBackupManager.exportJson(diary, source, prefs, "a", "test", true)
            val payload = DiaryBackupManager.decode(json)
            assertEquals(listOf("h1"), payload.personalHomeworks.map { it.id })
            assertEquals(listOf("p1"), payload.photos.map { it.id })
            assertTrue(payload.lessonNotes.isEmpty())

            val archive = ByteArrayOutputStream()
            ZipOutputStream(archive).use { zip ->
                zip.putNextEntry(ZipEntry("photos/sample.jpg"))
                zip.write(photo.readBytes())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("backup.json"))
                zip.write(json.toByteArray())
                zip.closeEntry()
            }
            val (text, files) = BackupZipHelper.extractZip(ByteArrayInputStream(archive.toByteArray()), staging) {}
            assertTrue(DiaryBackupManager.importJson(restored, prefs, "b", "test", text, files, photos).isFailure)
            assertTrue(restored.userHomeworkDao().getAllPersonalHomeworks("b").isEmpty())
            restored.userHomeworkDao().insertPersonalHomework(item.copy(studentId = "b"))
            assertTrue(DiaryBackupManager.importJson(restored, prefs, "a", "test", text, files, photos).isFailure)
            assertEquals(item.copy(studentId = "b"), restored.userHomeworkDao().getPersonalHomework("h1"))
            restored.userHomeworkDao().deletePersonalHomework("h1")
            val result = DiaryBackupManager.importJson(restored, prefs, "a", "test", text, files, photos).getOrThrow()
            assertEquals(1, result.photos)
            val saved = restored.personalAttachmentDao().getForOwner("homework", "h1").single()
            assertTrue(File(saved.localPath).readBytes().contentEquals(photo.readBytes()))
            restored.userHomeworkDao().movePersonalHomeworkDate("h1", 20_001)
            val repeated = DiaryBackupManager.importJson(restored, prefs, "a", "test", text, files, photos).getOrThrow()
            assertEquals(0, repeated.photos)
            assertTrue(repeated.skipped >= 2)
            assertEquals(20_001L, restored.userHomeworkDao().getAllPersonalHomeworks("a").single().dateEpochDay)
            assertEquals(1, restored.personalAttachmentDao().getAll().size)

            val homework = HomeworkRepository(diary, restored, AttachmentsRepository(restored))
            val check = ru.granit.diary.core.storage.db.entity.HomeworkCheckEntity("h1", true, 2)
            restored.userHomeworkDao().upsertCheck(check)
            val deleted = requireNotNull(homework.deletePersonal("h1"))
            assertTrue(restored.userHomeworkDao().getCheck("h1") == null)
            assertTrue(restored.personalAttachmentDao().getAll().isEmpty())
            assertTrue(restored.userHomeworkDao().getAllPersonalHomeworks("a").isEmpty())
            homework.restorePersonal(deleted)
            assertEquals(check, restored.userHomeworkDao().getCheck("h1"))
            assertEquals(item.copy(dateEpochDay = 20_001), restored.userHomeworkDao().getPersonalHomework("h1"))
            assertEquals(saved, restored.personalAttachmentDao().getForOwner("homework", "h1").single())
        } finally {
            source.close()
            restored.close()
            diary.close()
            root.deleteRecursively()
        }
    }
}
