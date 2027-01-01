package ru.granit.diary.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import ru.granit.diary.core.storage.db.DiaryDatabase
import ru.granit.diary.core.storage.db.UserDatabase
import ru.granit.diary.core.storage.db.entity.UserOwner
import ru.granit.diary.core.storage.db.entity.DayNoteEntity
import ru.granit.diary.core.storage.db.entity.GradeNoteEntity
import ru.granit.diary.core.storage.db.entity.LessonNoteEntity

/**
 * Типизированная работа с заметками к урокам (`lesson_notes`),
 * дням (`day_notes`) и оценкам/пропускам (`grade_notes`) в `granit_user.db`.
 */
internal class LessonNotesRepository(
    private val database: DiaryDatabase,
    private val userDatabase: UserDatabase,
) {
    fun observeLessonNotes(owner: UserOwner): Flow<Map<String, String>> =
        userDatabase.lessonNoteDao().observeAll(owner.portalId, owner.studentId).map { list ->
            list.associate { it.lessonId to it.text }
        }

    fun observeLessonNoteEntities(owner: UserOwner): Flow<Map<String, LessonNoteEntity>> =
        userDatabase.lessonNoteDao().observeAll(owner.portalId, owner.studentId).map { list ->
            list.associateBy { it.lessonId }
        }

    suspend fun getNotesWithReminders(owner: UserOwner): List<LessonNoteEntity> =
        userDatabase.lessonNoteDao().getNotesWithReminders(owner.portalId, owner.studentId)

    suspend fun saveLessonNote(owner: UserOwner, lessonId: String, text: String, reminderAtEpochMillis: Long?) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() && reminderAtEpochMillis == null) {
            userDatabase.lessonNoteDao().delete(owner.portalId, owner.studentId, lessonId)
        } else {
            val lesson = database.lessonDao().getLessonsByIds(owner.studentId, listOf(lessonId)).firstOrNull()
            val previous = userDatabase.lessonNoteDao().getForLesson(owner.portalId, owner.studentId, lessonId)
            userDatabase.lessonNoteDao().upsert(
                LessonNoteEntity(
                    portalId = owner.portalId,
                    studentId = owner.studentId,
                    dateEpochDay = lesson?.dateEpochDay ?: previous?.dateEpochDay,
                    subjectId = lesson?.subjectId ?: previous?.subjectId,
                    subjectName = lesson?.subjectName ?: previous?.subjectName,
                    lessonId = lessonId,
                    text = trimmed,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                    reminderAtEpochMillis = reminderAtEpochMillis,
                ),
            )
        }
    }

    suspend fun importLessonNotes(owner: UserOwner, notes: List<LessonNoteEntity>): Int = userDatabase.withTransaction {
        val dao = userDatabase.lessonNoteDao()
        val existing = dao.getAll(owner.portalId, owner.studentId).map { it.lessonId }.toSet()
        val fresh = notes.distinctBy { it.lessonId }.filterNot { it.lessonId in existing }
        if (fresh.isNotEmpty()) {
            val lessons = fresh.map { it.lessonId }.chunked(900).flatMap {
                database.lessonDao().getLessonsByIds(owner.studentId, it)
            }.associateBy { it.id }
            dao.upsertAll(fresh.map { note ->
                val lesson = lessons[note.lessonId]
                note.copy(
                    portalId = owner.portalId,
                    studentId = owner.studentId,
                    dateEpochDay = lesson?.dateEpochDay,
                    subjectId = lesson?.subjectId,
                    subjectName = lesson?.subjectName,
                )
            })
        }
        fresh.size
    }

    fun observeDayNotes(owner: UserOwner): Flow<Map<Long, String>> =
        userDatabase.dayNoteDao().observeForStudent(owner.portalId, owner.studentId).map { list ->
            list.associate { it.dateEpochDay to it.text }
        }

    suspend fun saveDayNote(owner: UserOwner, dateEpochDay: Long, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            userDatabase.dayNoteDao().delete(owner.portalId, owner.studentId, dateEpochDay)
        } else {
            userDatabase.dayNoteDao().upsert(
                DayNoteEntity(
                    portalId = owner.portalId,
                    studentId = owner.studentId,
                    dateEpochDay = dateEpochDay,
                    text = trimmed,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun observeGradeNotes(owner: UserOwner): Flow<Map<String, String>> =
        userDatabase.gradeNoteDao().observeAll(owner.portalId, owner.studentId).map { list ->
            list.associate { it.gradeId to it.text }
        }

    suspend fun saveGradeNote(owner: UserOwner, gradeId: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            userDatabase.gradeNoteDao().delete(owner.portalId, owner.studentId, gradeId)
        } else {
            val grade = database.gradeDao().observeAllGrades(owner.studentId).first().find { it.id == gradeId }
            val previous = userDatabase.gradeNoteDao().getForGrade(owner.portalId, owner.studentId, gradeId)
            userDatabase.gradeNoteDao().upsert(
                GradeNoteEntity(
                    portalId = owner.portalId,
                    studentId = owner.studentId,
                    dateEpochDay = grade?.dateEpochDay ?: previous?.dateEpochDay,
                    subjectId = grade?.subjectId ?: previous?.subjectId,
                    subjectName = grade?.subjectName ?: previous?.subjectName,
                    rawValue = grade?.rawValue ?: previous?.rawValue,
                    gradeId = gradeId,
                    text = trimmed,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                ),
            )
        }
    }
}
