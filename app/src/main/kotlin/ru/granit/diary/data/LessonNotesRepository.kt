package ru.granit.diary.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ru.granit.diary.core.storage.db.UserDatabase
import ru.granit.diary.core.storage.db.entity.DayNoteEntity
import ru.granit.diary.core.storage.db.entity.GradeNoteEntity
import ru.granit.diary.core.storage.db.entity.LessonNoteEntity

/**
 * Типизированная работа с заметками к урокам (`lesson_notes`),
 * дням (`day_notes`) и оценкам/пропускам (`grade_notes`) в `granit_user.db`.
 */
internal class LessonNotesRepository(
    private val userDatabase: UserDatabase,
) {
    fun observeLessonNotes(): Flow<Map<String, String>> =
        userDatabase.lessonNoteDao().observeAll().map { list ->
            list.associate { it.lessonId to it.text }
        }

    fun observeLessonNoteEntities(): Flow<Map<String, LessonNoteEntity>> =
        userDatabase.lessonNoteDao().observeAll().map { list ->
            list.associateBy { it.lessonId }
        }

    suspend fun getNotesWithReminders(): List<LessonNoteEntity> =
        userDatabase.lessonNoteDao().getNotesWithReminders()

    suspend fun saveLessonNote(lessonId: String, text: String, reminderAtEpochMillis: Long?) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() && reminderAtEpochMillis == null) {
            userDatabase.lessonNoteDao().delete(lessonId)
        } else {
            userDatabase.lessonNoteDao().upsert(
                LessonNoteEntity(
                    lessonId = lessonId,
                    text = trimmed,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                    reminderAtEpochMillis = reminderAtEpochMillis,
                ),
            )
        }
    }

    suspend fun importLessonNotes(notes: List<LessonNoteEntity>): Int = userDatabase.withTransaction {
        val dao = userDatabase.lessonNoteDao()
        val existing = dao.getAll().map { it.lessonId }.toSet()
        val fresh = notes.distinctBy { it.lessonId }.filterNot { it.lessonId in existing }
        if (fresh.isNotEmpty()) dao.upsertAll(fresh)
        fresh.size
    }

    fun observeDayNotes(studentId: String): Flow<Map<Long, String>> =
        userDatabase.dayNoteDao().observeForStudent(studentId).map { list ->
            list.associate { it.dateEpochDay to it.text }
        }

    suspend fun saveDayNote(studentId: String, dateEpochDay: Long, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            userDatabase.dayNoteDao().delete(studentId, dateEpochDay)
        } else {
            userDatabase.dayNoteDao().upsert(
                DayNoteEntity(
                    studentId = studentId,
                    dateEpochDay = dateEpochDay,
                    text = trimmed,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun observeGradeNotes(): Flow<Map<String, String>> =
        userDatabase.gradeNoteDao().observeAll().map { list ->
            list.associate { it.gradeId to it.text }
        }

    suspend fun saveGradeNote(gradeId: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            userDatabase.gradeNoteDao().delete(gradeId)
        } else {
            userDatabase.gradeNoteDao().upsert(
                GradeNoteEntity(
                    gradeId = gradeId,
                    text = trimmed,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                ),
            )
        }
    }
}
