package ru.granit.diary.core.storage.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "students")
data class StudentEntity(
    @PrimaryKey val id: String,
    val fullName: String,
    val shortName: String,
    val className: String,
    val schoolName: String,
    val educationId: String,
    val groupId: String = "",
)

@Entity(tableName = "periods")
data class PeriodEntity(
    @PrimaryKey val id: String,
    val studentId: String,
    val title: String,
    val fullTitle: String,
    val type: String,
    val startDateEpochDay: Long,
    val endDateEpochDay: Long,
    val isCurrent: Boolean,
)

@Entity(tableName = "lessons")
data class LessonEntity(
    @PrimaryKey val id: String,
    val studentId: String,
    val dateEpochDay: Long,
    val number: Int,
    val startTimeMinutes: Int,
    val endTimeMinutes: Int,
    val subjectId: String,
    val subjectName: String,
    val teacherName: String?,
    val room: String?,
    val topic: String?,
    val isCancelled: Boolean = false,
)

@Entity(tableName = "grades")
data class GradeEntity(
    @PrimaryKey val id: String,
    val studentId: String,
    val subjectId: String,
    val subjectName: String,
    val lessonId: String?,
    val dateEpochDay: Long,
    val value: Int?,
    val rawValue: String,
    val weight: Double,
    val workType: String?,
    val comment: String?,
    val periodId: String?,
    val isAttendanceMark: Boolean,
)

@Entity(
    tableName = "final_grades",
    primaryKeys = ["studentId", "subjectId", "periodId"],
)
data class FinalGradeEntity(
    val studentId: String,
    val subjectId: String,
    val subjectName: String,
    val periodId: String,
    val value: Int?,
    val rawValue: String,
)

@Entity(tableName = "homeworks")
data class HomeworkEntity(
    @PrimaryKey val id: String,
    val studentId: String,
    val subjectId: String,
    val subjectName: String,
    val lessonId: String?,
    val dateEpochDay: Long,
    val text: String,
    val attachmentsJson: String,
)

/**
 * Отдельная таблица для локальных отметок выполнения ДЗ.
 * Синхронизация с порталом никогда не перезаписывает эту таблицу.
 */
@Entity(tableName = "homework_checks")
data class HomeworkCheckEntity(
    @PrimaryKey val homeworkId: String,
    val isCompleted: Boolean,
    val updatedAtEpochMillis: Long,
)

/**
 * Отдельная таблица для личных заданий, добавленных пользователем вручную.
 */
@Entity(tableName = "personal_homeworks")
data class PersonalHomeworkEntity(
    @PrimaryKey val id: String,
    val studentId: String,
    val subjectId: String,
    val subjectName: String,
    val dateEpochDay: Long,
    val text: String,
    val createdAtEpochMillis: Long,
)

/**
 * Метаданные синхронизации (время последнего успешного обновления и последняя ошибка).
 */
@Entity(tableName = "sync_meta")
data class SyncMetaEntity(
    @PrimaryKey val key: String,
    val lastSuccessEpochMillis: Long?,
    val lastAttemptEpochMillis: Long?,
    val lastErrorType: String?,
)

@Entity(tableName = "teachers")
data class TeacherEntity(
    @PrimaryKey val id: String,
    val studentId: String,
    val fullName: String,
    val positionName: String?,
    val subjectsJson: String,
)

/**
 * Отдельная таблица для пользовательских коэффициентов (весов) оценок.
 * Синхронизация с порталом никогда не перезаписывает выбранные пользователем веса.
 */
@Entity(tableName = "grade_weight_overrides")
data class GradeWeightOverrideEntity(
    @PrimaryKey val gradeId: String,
    val weight: Double,
    val updatedAtEpochMillis: Long,
)

/**
 * Отдельная таблица для личных заметок к урокам (например: «принести форму», «лабораторная»).
 */
@Entity(tableName = "lesson_notes")
data class LessonNoteEntity(
    @PrimaryKey val lessonId: String,
    val text: String,
    val updatedAtEpochMillis: Long,
    val reminderAtEpochMillis: Long? = null,
)
