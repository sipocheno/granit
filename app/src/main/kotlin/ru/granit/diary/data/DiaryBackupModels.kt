package ru.granit.diary.data

import kotlinx.serialization.Serializable

@Serializable
data class GranitBackupPayload(
    val version: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtEpochMillis: Long = System.currentTimeMillis(),
    val homeworkChecks: List<BackupCheckItem> = emptyList(),
    val personalHomeworks: List<BackupPersonalHwItem> = emptyList(),
    val lessonNotes: List<BackupLessonNoteItem> = emptyList(),
    val dayNotes: List<BackupDayNoteItem> = emptyList(),
    val gradeNotes: List<BackupGradeNoteItem> = emptyList(),
    val gradeWeightOverrides: List<BackupWeightItem> = emptyList(),
    val workTypeWeights: Map<String, Double> = emptyMap(),
    val bellProfileDates: List<BackupBellProfileDateItem> = emptyList(),
    val prioritySubjects: Set<String> = emptySet(),
    val subjectNotificationSounds: Map<String, String> = emptyMap(),
    val subjectTargets: Map<String, Int> = emptyMap(),
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 3
    }
}

@Serializable
data class BackupBellProfileDateItem(
    val dateEpochDay: Long,
    val profileId: String,
)

@Serializable
data class BackupCheckItem(val homeworkId: String, val isCompleted: Boolean, val updatedAt: Long)

@Serializable
data class BackupPersonalHwItem(
    val id: String,
    val subjectId: String,
    val subjectName: String,
    val dateEpochDay: Long,
    val text: String,
    val createdAt: Long,
    val isInProgress: Boolean = false,
    val isHighPriority: Boolean = false,
    val seriesId: String? = null,
)

@Serializable
data class BackupLessonNoteItem(
    val lessonId: String,
    val text: String,
    val updatedAt: Long,
    val reminderAt: Long? = null,
)

@Serializable
data class BackupDayNoteItem(
    val dateEpochDay: Long,
    val text: String,
    val updatedAt: Long,
)

@Serializable
data class BackupGradeNoteItem(
    val gradeId: String,
    val text: String,
    val updatedAt: Long,
)

@Serializable
data class BackupWeightItem(val gradeId: String, val weight: Double, val updatedAt: Long)
