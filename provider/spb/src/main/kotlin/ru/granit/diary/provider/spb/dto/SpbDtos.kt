package ru.granit.diary.provider.spb.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class SpbEnvelope<T>(
    val data: T? = null,
    val error: String? = null,
)

@Serializable
internal data class SpbItemsData<T>(
    val items: List<T> = emptyList(),
)

@Serializable
internal data class SpbStudentDto(
    @SerialName("educations") val educations: List<SpbEducationDto> = emptyList(),
    @SerialName("surname") val surname: String = "",
    @SerialName("firstname") val firstname: String = "",
    @SerialName("middlename") val middlename: String? = null,
    @SerialName("identity") val identity: SpbIdentityDto? = null,
)

@Serializable
internal data class SpbIdentityDto(
    val id: Long = 0L,
)

@Serializable
internal data class SpbEducationDto(
    @SerialName("education_id") val educationId: Long = 0L,
    @SerialName("group_name") val groupName: String = "",
    @SerialName("institution_name") val institutionName: String = "",
)

@Serializable
internal data class SpbPeriodDto(
    val id: Long = 0L,
    val name: String = "",
    @SerialName("date_from") val dateFrom: String = "",
    @SerialName("date_to") val dateTo: String = "",
    @SerialName("is_current") val isCurrent: Boolean = false,
)

@Serializable
internal data class SpbLessonDto(
    val id: Long = 0L,
    val datetime: String? = null,
    val date: String? = null,
    @SerialName("datetime_from") val datetimeFrom: String? = null,
    @SerialName("datetime_to") val datetimeTo: String? = null,
    @SerialName("lesson_number") val lessonNumber: Int = 0,
    val number: Int? = null,
    @SerialName("subject_id") val subjectId: Long = 0L,
    @SerialName("subject_name") val subjectName: String = "",
    @SerialName("teacher_name") val teacherName: String? = null,
    val room: String? = null,
    @SerialName("topic") val topic: String? = null,
    @SerialName("tasks") val tasks: List<SpbHomeworkDto> = emptyList(),
    @SerialName("estimates") val estimates: List<SpbGradeDto> = emptyList(),
)

@Serializable
internal data class SpbGradeDto(
    val id: Long = 0L,
    @SerialName("subject_id") val subjectId: Long = 0L,
    @SerialName("subject_name") val subjectName: String = "",
    @SerialName("lesson_id") val lessonId: Long? = null,
    val date: String = "",
    @SerialName("estimate_value_name") val estimateValueName: String = "",
    @SerialName("estimate_type_name") val estimateTypeName: String? = null,
    @SerialName("estimate_comment") val estimateComment: String? = null,
    val weight: Double? = null,
    @SerialName("period_id") val periodId: Long? = null,
)

@Serializable
internal data class SpbFinalGradeDto(
    @SerialName("subject_id") val subjectId: Long = 0L,
    @SerialName("subject_name") val subjectName: String = "",
    @SerialName("period_id") val periodId: Long = 0L,
    @SerialName("estimate_value_name") val estimateValueName: String = "",
)

@Serializable
internal data class SpbHomeworkDto(
    val id: Long = 0L,
    @SerialName("subject_id") val subjectId: Long = 0L,
    @SerialName("subject_name") val subjectName: String = "",
    @SerialName("lesson_id") val lessonId: Long? = null,
    @SerialName("date_to") val dateTo: String? = null,
    val date: String? = null,
    @SerialName("task_name") val taskName: String = "",
    val files: List<SpbAttachmentDto> = emptyList(),
)

@Serializable
internal data class SpbAttachmentDto(
    val id: Long = 0L,
    @SerialName("file_name") val fileName: String = "",
    val url: String = "",
    @SerialName("size") val sizeBytes: Long? = null,
)
