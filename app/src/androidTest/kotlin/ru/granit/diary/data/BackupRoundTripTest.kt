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
import ru.granit.diary.core.storage.db.entity.UserOwner
import ru.granit.diary.core.storage.db.entity.HomeworkCheckEntity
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
                db.execSQL("INSERT INTO personal_homeworks VALUES ('h1', 'a', 'math', 'Алгебра', 20000, 'ДЗ', 44, 0, 0, NULL)")
                db.execSQL("INSERT INTO personal_attachments VALUES ('p1', 'homework', 'h1', 'photo.jpg', 'Фото', 45)")
                db.version = 1
            }
            val db = Room.databaseBuilder(context, UserDatabase::class.java, path.absolutePath)
                .addMigrations(UserDatabase.MIGRATION_1_2).build()
            try {
                assertEquals(4L, db.countUnknownOwnerRows())
                assertTrue(db.userHomeworkDao().getAllChecks("test", "a").isEmpty())
                assertTrue(db.dayNoteDao().getAllForStudent("", "a").isEmpty())
                assertTrue(db.personalAttachmentDao().getAll("test", "a").isEmpty())
                assertEquals(listOf("photo.jpg"), db.personalAttachmentDao().getReferencedPaths())
                val sqlite = db.openHelper.readableDatabase
                sqlite.query("SELECT homeworkId, isCompleted, updatedAtEpochMillis FROM homework_checks WHERE portalId = '' AND studentId = '' AND homeworkKind = ''").use {
                    assertTrue(it.moveToFirst())
                    assertEquals("h1", it.getString(0))
                    assertEquals(1, it.getInt(1))
                    assertEquals(42L, it.getLong(2))
                }
                sqlite.query("SELECT text FROM day_notes WHERE portalId = '' AND studentId = 'a'").use {
                    assertTrue(it.moveToFirst())
                    assertEquals("Запись", it.getString(0))
                }
                sqlite.query("SELECT updatedAtEpochMillis FROM personal_homeworks WHERE portalId = '' AND studentId = 'a'").use {
                    assertTrue(it.moveToFirst())
                    assertEquals(44L, it.getLong(0))
                }
                sqlite.query("SELECT ownerKind, ownerId FROM personal_attachments WHERE portalId = '' AND studentId = ''").use {
                    assertTrue(it.moveToFirst())
                    assertEquals("homework", it.getString(0))
                    assertEquals("h1", it.getString(1))
                }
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

            val item = PersonalHomeworkEntity("h1", "math", "Математика", 20_000, "Задание", 1,
                portalId = "test", studentId = "a", updatedAtEpochMillis = 1)
            source.userHomeworkDao().upsertPersonalHomework(item)
            source.userHomeworkDao().upsertPersonalHomework(item.copy(id = "h2", studentId = "b"))
            val photo = File(root, "sample.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val link = PersonalAttachmentEntity("p1", "homework", "h1", photo.absolutePath, "Фото", 1, "test", "a")
            source.personalAttachmentDao().upsert(link)
            source.personalAttachmentDao().upsert(link.copy(id = "p2", ownerId = "h2", studentId = "b"))
            source.lessonNoteDao().upsert(LessonNoteEntity("missing", "Другая запись", 1, portalId = "test", studentId = "a"))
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
            assertTrue(restored.userHomeworkDao().getAllPersonalHomeworks("test", "b").isEmpty())
            restored.userHomeworkDao().insertPersonalHomework(item.copy(studentId = "b"))
            val result = DiaryBackupManager.importJson(restored, prefs, "a", "test", text, files, photos).getOrThrow()
            assertEquals(1, result.photos)
            assertEquals(item.copy(studentId = "b"), restored.userHomeworkDao().getPersonalHomework("test", "b", "h1"))
            val saved = restored.personalAttachmentDao().getForOwner("test", "a", "homework", "h1").single()
            assertTrue(File(saved.localPath).readBytes().contentEquals(photo.readBytes()))
            restored.userHomeworkDao().movePersonalHomeworkDate("test", "a", "h1", 20_001, 3)
            val repeated = DiaryBackupManager.importJson(restored, prefs, "a", "test", text, files, photos).getOrThrow()
            assertEquals(0, repeated.photos)
            assertTrue(repeated.skipped >= 2)
            assertEquals(20_001L, restored.userHomeworkDao().getAllPersonalHomeworks("test", "a").single().dateEpochDay)
            assertEquals(1, restored.personalAttachmentDao().getAll("test", "a").size)

            val homework = HomeworkRepository(diary, restored, AttachmentsRepository(restored))
            val owner = UserOwner("test", "a")
            homework.addPersonal(owner, "math", "Математика", java.time.LocalDate.ofEpochDay(20_001), "Правка", "h1")
            val edited = requireNotNull(restored.userHomeworkDao().getPersonalHomework("test", "a", "h1"))
            assertEquals(1L, edited.createdAtEpochMillis)
            assertTrue(edited.updatedAtEpochMillis > 3L)
            val check = HomeworkCheckEntity("h1", true, 2, "test", "a", "personal")
            restored.userHomeworkDao().upsertCheck(check)
            val deleted = requireNotNull(homework.deletePersonal(owner, "h1"))
            assertTrue(restored.userHomeworkDao().getCheck("test", "a", "personal", "h1") == null)
            assertTrue(restored.personalAttachmentDao().getAll("test", "a").isEmpty())
            assertTrue(restored.userHomeworkDao().getAllPersonalHomeworks("test", "a").isEmpty())
            homework.restorePersonal(deleted)
            assertEquals(check, restored.userHomeworkDao().getCheck("test", "a", "personal", "h1"))
            assertEquals(edited, restored.userHomeworkDao().getPersonalHomework("test", "a", "h1"))
            assertEquals(saved, restored.personalAttachmentDao().getForOwner("test", "a", "homework", "h1").single())
        } finally {
            source.close()
            restored.close()
            diary.close()
            root.deleteRecursively()
        }
    }

    @Test
    fun identicalHomeworkIdsAreIndependentAcrossOwnersAndKinds() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java).build()
        try {
            val dao = db.userHomeworkDao()
            val check = HomeworkCheckEntity("h1", true, 1, "test", "a", "personal")
            dao.upsertCheck(check)
            dao.upsertCheck(check.copy(homeworkKind = "portal", isCompleted = false))
            dao.upsertCheck(check.copy(studentId = "b"))
            dao.upsertCheck(check.copy(portalId = "other"))
            dao.deleteCheck("test", "a", "personal", "h1")
            assertEquals(false, dao.getCheck("test", "a", "portal", "h1")?.isCompleted)
            assertEquals(true, dao.getCheck("test", "b", "personal", "h1")?.isCompleted)
            assertEquals(true, dao.getCheck("other", "a", "personal", "h1")?.isCompleted)
            val photos = db.personalAttachmentDao()
            val link = PersonalAttachmentEntity("p1", "homework", "h1", "one", "Фото", 1, "test", "a")
            photos.upsert(link)
            photos.upsert(link.copy(id = "p2", ownerKind = "portal_homework", localPath = "two"))
            photos.upsert(link.copy(studentId = "b"))
            photos.deleteForOwner("test", "a", "homework", "h1")
            assertEquals(listOf("p2"), photos.getAll("test", "a").map { it.id })
            assertEquals(listOf(link.copy(studentId = "b")), photos.getAll("test", "b"))
        } finally {
            db.close()
        }
    }
}
