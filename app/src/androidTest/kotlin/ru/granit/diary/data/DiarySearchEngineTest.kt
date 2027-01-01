package ru.granit.diary.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import ru.granit.diary.core.storage.db.DiaryDatabase
import ru.granit.diary.core.storage.db.UserDatabase
import ru.granit.diary.core.storage.db.entity.DayNoteEntity
import ru.granit.diary.core.storage.db.entity.GradeEntity
import ru.granit.diary.core.storage.db.entity.GradeNoteEntity
import ru.granit.diary.core.storage.db.entity.LessonEntity
import ru.granit.diary.core.storage.db.entity.LessonNoteEntity

class DiarySearchEngineTest {
    @Test
    fun searchOnlyReturnsNotesOwnedBySelectedStudent() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val today = AppClock.today.value.toEpochDay()
        val oldDay = today - 200
        val text = "Повторить"
        val diary = Room.inMemoryDatabaseBuilder(context, DiaryDatabase::class.java).build()
        val user = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java).build()
        try {
            val lesson = LessonEntity(
                id = "lesson-a", studentId = "a", dateEpochDay = oldDay, number = 1,
                startTimeMinutes = 540, endTimeMinutes = 585, subjectId = "math",
                subjectName = "Алгебра", teacherName = null, room = null, topic = text,
            )
            val grade = GradeEntity(
                id = "grade-a", studentId = "a", subjectId = "math", subjectName = "Алгебра",
                lessonId = null, dateEpochDay = today, value = 5, rawValue = "5", weight = 1.0,
                workType = null, comment = null, periodId = null, isAttendanceMark = false,
            )
            diary.lessonDao().insertAll(listOf(lesson, lesson.copy(id = "lesson-b", studentId = "b", dateEpochDay = today)))
            diary.gradeDao().insertAll(listOf(grade, grade.copy(id = "grade-b", studentId = "b")))
            for (suffix in listOf("a", "b")) {
                user.lessonNoteDao().upsert(LessonNoteEntity("lesson-$suffix", text, 0, portalId = "test", studentId = suffix))
                user.gradeNoteDao().upsert(GradeNoteEntity("grade-$suffix", text, 0, portalId = "test", studentId = suffix))
            }
            user.dayNoteDao().upsert(DayNoteEntity(today, text, 0, "test", "a"))
            val first = DiarySearchEngine.load(diary, user, "a", "test").search("повторить")
            assertEquals(setOf("note-lesson-a", "gradenote-grade-a", "daynote-$today"), first.map { it.id }.toSet())
            assertEquals(oldDay, first.single { it.id == "note-lesson-a" }.date?.toEpochDay())
            val second = DiarySearchEngine.load(diary, user, "b", "test").search("повторить")
            assertEquals(setOf("topic-lesson-b", "note-lesson-b", "gradenote-grade-b"), second.map { it.id }.toSet())
            assertEquals(emptyList<DiarySearchHit>(), DiarySearchEngine.load(diary, user, "a", "other").search(text))
        } finally {
            user.close()
            diary.close()
        }
    }

    @Test
    fun searchUsesSavedContextWithEmptyCache() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val diary = Room.inMemoryDatabaseBuilder(context, DiaryDatabase::class.java).build()
        val user = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java).build()
        try {
            val note = LessonNoteEntity(
                "lesson", "Повторить", 1, portalId = "test", studentId = "a",
                dateEpochDay = 20_000, subjectId = "math", subjectName = "Алгебра",
            )
            user.lessonNoteDao().upsert(note)
            user.lessonNoteDao().upsert(note.copy(portalId = "other", text = "Чужая заметка"))
            user.gradeNoteDao().upsert(GradeNoteEntity(
                "grade", "Повторить", 1, "test", "a", 20_001, "geo", "Геометрия", "5",
            ))
            user.lessonNoteDao().upsert(LessonNoteEntity(
                "missing", "Повторить", 1, portalId = "test", studentId = "a",
            ))
            val hits = DiarySearchEngine.load(diary, user, "a", "test").search("повторить")
            assertEquals(listOf("gradenote-grade", "note-lesson", "note-missing"), hits.map { it.id })
            assertEquals(listOf(20_001L, 20_000L, null), hits.map { it.date?.toEpochDay() })
            assertEquals("Алгебра", hits[1].subjectName)
            assertEquals("geo", hits[0].subjectId)
            assertEquals(listOf(null, null, null), hits.map { it.lessonId })
        } finally {
            user.close()
            diary.close()
        }
    }
}
