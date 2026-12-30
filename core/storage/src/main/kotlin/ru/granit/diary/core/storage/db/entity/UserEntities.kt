package ru.granit.diary.core.storage.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Локальные отметки выполнения ДЗ (живут в отдельной БД `granit_user.db`).
 */
@Entity(tableName = "homework_checks")
data class HomeworkCheckEntity(
    @PrimaryKey val homeworkId: String,
    val isCompleted: Boolean,
    val updatedAtEpochMillis: Long,
)

/**
 * Личные задания, добавленные пользователем вручную.
 */
@Entity(
    tableName = "personal_homeworks",
    indices = [Index(value = ["studentId", "dateEpochDay"])],
)
data class PersonalHomeworkEntity(
    @PrimaryKey val id: String,
    val studentId: String,
    val subjectId: String,
    val subjectName: String,
    val dateEpochDay: Long,
    val text: String,
    val createdAtEpochMillis: Long,
    val isInProgress: Boolean = false,
    val isHighPriority: Boolean = false,
    val seriesId: String? = null,
)

/**
 * Пользовательские коэффициенты (веса) оценок.
 */
@Entity(tableName = "grade_weight_overrides")
data class GradeWeightOverrideEntity(
    @PrimaryKey val gradeId: String,
    val weight: Double,
    val updatedAtEpochMillis: Long,
)

/**
 * Личные заметки к урокам (с опциональным напоминанием).
 */
@Entity(tableName = "lesson_notes")
data class LessonNoteEntity(
    @PrimaryKey val lessonId: String,
    val text: String,
    val updatedAtEpochMillis: Long,
    val reminderAtEpochMillis: Long? = null,
)

/**
 * Личные заметки / теги на конкретный учебный день (разделены по `studentId`).
 */
@Entity(
    tableName = "day_notes",
    primaryKeys = ["studentId", "dateEpochDay"],
)
data class DayNoteEntity(
    val studentId: String,
    val dateEpochDay: Long,
    val text: String,
    val updatedAtEpochMillis: Long,
)

/**
 * Личные заметки / причины к конкретным оценкам и пропускам.
 */
@Entity(tableName = "grade_notes")
data class GradeNoteEntity(
    @PrimaryKey val gradeId: String,
    val text: String,
    val updatedAtEpochMillis: Long,
)

/**
 * Локальные фото/файлы, прикреплённые к личному ДЗ или заметке урока.
 * [ownerKind] = "homework" | "lesson_note".
 */
@Entity(
    tableName = "personal_attachments",
    indices = [Index(value = ["ownerKind", "ownerId"])],
)
data class PersonalAttachmentEntity(
    @PrimaryKey val id: String,
    val ownerKind: String,
    val ownerId: String,
    val localPath: String,
    val displayName: String,
    val createdAtEpochMillis: Long,
)

/**
 * Журнал изменений расписания (замены, переносы кабинетов, отмены).
 */
@Entity(
    tableName = "schedule_changes",
    indices = [
        Index(value = ["studentId", "detectedAtEpochMillis"]),
        Index(value = ["studentId", "isRead"]),
    ],
)
data class ScheduleChangeEntity(
    @PrimaryKey val id: String,
    val studentId: String,
    val dateEpochDay: Long,
    val lessonNumber: Int,
    val subjectId: String,
    val subjectName: String,
    val description: String,
    val detectedAtEpochMillis: Long,
    val isRead: Boolean = false,
)

/**
 * Привязка конкретного профиля звонков к дате (сокращённый день, экзамены и т.д.).
 * Разделена по `studentId` для семей с детьми в разных школах или сменах.
 */
@Entity(
    tableName = "bell_profile_dates",
    primaryKeys = ["studentId", "dateEpochDay"],
)
data class BellProfileDateEntity(
    val dateEpochDay: Long,
    val profileId: String,
    val studentId: String = "",
)
