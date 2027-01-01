package ru.granit.diary.core.storage.db.entity

import androidx.room.Entity
import androidx.room.Index

data class UserOwner(val portalId: String, val studentId: String) {
    init {
        require(portalId.isNotBlank() && studentId.isNotBlank())
    }
}

/**
 * Локальные отметки выполнения ДЗ (живут в отдельной БД `granit_user.db`).
 */
@Entity(
    tableName = "homework_checks",
    primaryKeys = ["portalId", "studentId", "homeworkKind", "homeworkId"],
)
data class HomeworkCheckEntity(
    val homeworkId: String,
    val isCompleted: Boolean,
    val updatedAtEpochMillis: Long,
    val portalId: String,
    val studentId: String,
    val homeworkKind: String,
)

/**
 * Личные задания, добавленные пользователем вручную.
 */
@Entity(
    tableName = "personal_homeworks",
    primaryKeys = ["portalId", "studentId", "id"],
    indices = [
        Index(value = ["portalId", "studentId", "dateEpochDay"]),
        Index(value = ["portalId", "studentId", "seriesId"]),
    ],
)
data class PersonalHomeworkEntity(
    val id: String,
    val subjectId: String,
    val subjectName: String,
    val dateEpochDay: Long,
    val text: String,
    val createdAtEpochMillis: Long,
    val isInProgress: Boolean = false,
    val isHighPriority: Boolean = false,
    val seriesId: String? = null,
    val portalId: String,
    val studentId: String,
    val updatedAtEpochMillis: Long,
)

/**
 * Пользовательские коэффициенты (веса) оценок.
 */
@Entity(
    tableName = "grade_weight_overrides",
    primaryKeys = ["portalId", "studentId", "gradeId"],
)
data class GradeWeightOverrideEntity(
    val gradeId: String,
    val weight: Double,
    val updatedAtEpochMillis: Long,
    val portalId: String,
    val studentId: String,
    val dateEpochDay: Long? = null,
    val subjectId: String? = null,
    val subjectName: String? = null,
)

/**
 * Личные заметки к урокам (с опциональным напоминанием).
 */
@Entity(
    tableName = "lesson_notes",
    primaryKeys = ["portalId", "studentId", "lessonId"],
    indices = [
        Index(value = ["portalId", "studentId", "reminderAtEpochMillis"]),
    ],
)
// До привязки при импорте Markdown заметка существует только в памяти.
data class LessonNoteEntity(
    val lessonId: String,
    val text: String,
    val updatedAtEpochMillis: Long,
    val reminderAtEpochMillis: Long? = null,
    val portalId: String = "",
    val studentId: String = "",
    val dateEpochDay: Long? = null,
    val subjectId: String? = null,
    val subjectName: String? = null,
)

/**
 * Личные заметки / теги на конкретный учебный день (разделены по `studentId`).
 */
@Entity(
    tableName = "day_notes",
    primaryKeys = ["portalId", "studentId", "dateEpochDay"],
)
data class DayNoteEntity(
    val dateEpochDay: Long,
    val text: String,
    val updatedAtEpochMillis: Long,
    val portalId: String,
    val studentId: String,
)

/**
 * Личные заметки / причины к конкретным оценкам и пропускам.
 */
@Entity(
    tableName = "grade_notes",
    primaryKeys = ["portalId", "studentId", "gradeId"],
)
data class GradeNoteEntity(
    val gradeId: String,
    val text: String,
    val updatedAtEpochMillis: Long,
    val portalId: String,
    val studentId: String,
    val dateEpochDay: Long? = null,
    val subjectId: String? = null,
    val subjectName: String? = null,
    val rawValue: String? = null,
)

/**
 * Локальные фото/файлы, прикреплённые к личному ДЗ или заметке урока.
 * [ownerKind] = "homework" (личное) | "portal_homework" | "lesson_note".
 */
@Entity(
    tableName = "personal_attachments",
    primaryKeys = ["portalId", "studentId", "id"],
    indices = [
        Index(value = ["portalId", "studentId", "ownerKind", "ownerId"]),
    ],
)
data class PersonalAttachmentEntity(
    val id: String,
    val ownerKind: String,
    val ownerId: String,
    val localPath: String,
    val displayName: String,
    val createdAtEpochMillis: Long,
    val portalId: String,
    val studentId: String,
)

/**
 * Журнал изменений расписания (замены, переносы кабинетов, отмены).
 */
@Entity(
    tableName = "schedule_changes",
    primaryKeys = ["portalId", "studentId", "id"],
    indices = [
        Index(value = ["portalId", "studentId", "detectedAtEpochMillis"]),
        Index(value = ["portalId", "studentId", "isRead"]),
    ],
)
data class ScheduleChangeEntity(
    val id: String,
    val dateEpochDay: Long,
    val lessonNumber: Int,
    val subjectId: String,
    val subjectName: String,
    val description: String,
    val detectedAtEpochMillis: Long,
    val isRead: Boolean = false,
    val portalId: String,
    val studentId: String,
)

/**
 * Привязка конкретного профиля звонков к дате (сокращённый день, экзамены и т.д.).
 * Разделена по `studentId` для семей с детьми в разных школах или сменах.
 */
@Entity(
    tableName = "bell_profile_dates",
    primaryKeys = ["portalId", "studentId", "dateEpochDay"],
)
data class BellProfileDateEntity(
    val dateEpochDay: Long,
    val profileId: String,
    val portalId: String,
    val studentId: String,
    val updatedAtEpochMillis: Long,
)
