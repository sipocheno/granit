package ru.granit.diary.core.storage.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import ru.granit.diary.core.model.contract.PortalIds

@Entity(
    tableName = "students",
    indices = [Index(value = ["providerId"])],
)
data class StudentEntity(
    @PrimaryKey val id: String,
    val fullName: String,
    val shortName: String,
    val className: String,
    val schoolName: String,
    val providerId: String = PortalIds.SPB,
    val extrasJson: String = "{}",
)

@Entity(
    tableName = "periods",
    indices = [Index(value = ["studentId"])],
)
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

@Entity(
    tableName = "lessons",
    indices = [
        Index(value = ["studentId", "dateEpochDay"]),
        Index(value = ["studentId", "subjectId"]),
    ],
)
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

@Entity(
    tableName = "grades",
    indices = [
        Index(value = ["studentId", "periodId"]),
        Index(value = ["studentId", "dateEpochDay"]),
        Index(value = ["studentId", "subjectId"]),
    ],
)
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
    primaryKeys = ["studentId", "subjectId", "periodId", "estimateTypeCode"],
    indices = [
        Index(value = ["studentId", "periodId"]),
        Index(value = ["studentId"]),
    ],
)
data class FinalGradeEntity(
    val studentId: String,
    val subjectId: String,
    val subjectName: String,
    val periodId: String,
    val value: Int?,
    val rawValue: String,
    val estimateTypeCode: String = "",
    val estimateTypeName: String = "",
    val dateEpochDay: Long = 0L,
)

@Entity(
    tableName = "homeworks",
    indices = [
        Index(value = ["studentId", "dateEpochDay"]),
        Index(value = ["studentId", "subjectId"]),
    ],
)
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
 * Метаданные синхронизации (время последнего успешного обновления и последняя ошибка).
 */
@Entity(tableName = "sync_meta")
data class SyncMetaEntity(
    @PrimaryKey val key: String,
    val lastSuccessEpochMillis: Long?,
    val lastAttemptEpochMillis: Long?,
    val lastErrorType: String?,
)

@Entity(
    tableName = "teachers",
    indices = [Index(value = ["studentId"])],
)
data class TeacherEntity(
    @PrimaryKey val id: String,
    val studentId: String,
    val fullName: String,
    val positionName: String?,
    val subjectsJson: String,
)
