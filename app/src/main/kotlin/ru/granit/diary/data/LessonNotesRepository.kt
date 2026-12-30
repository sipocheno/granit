package ru.granit.diary.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ru.granit.diary.core.storage.db.UserDatabase
import ru.granit.diary.core.storage.db.entity.LessonNoteEntity

/**
 * Работа с личными заметками к урокам и напоминаниями в `granit_user.db`.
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

    suspend fun importLessonNotes(notes: List<LessonNoteEntity>) {
        if (notes.isNotEmpty()) {
            userDatabase.lessonNoteDao().upsertAll(notes)
        }
    }
}
