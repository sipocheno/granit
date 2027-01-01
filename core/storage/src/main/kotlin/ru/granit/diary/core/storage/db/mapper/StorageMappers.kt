package ru.granit.diary.core.storage.db.mapper

import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.granit.diary.core.model.contract.ParseDiagnostics
import ru.granit.diary.core.model.entity.Attachment
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.PeriodType
import ru.granit.diary.core.model.entity.Student
import ru.granit.diary.core.model.entity.Teacher
import ru.granit.diary.core.storage.db.entity.FinalGradeEntity
import ru.granit.diary.core.storage.db.entity.GradeEntity
import ru.granit.diary.core.storage.db.entity.HomeworkEntity
import ru.granit.diary.core.storage.db.entity.LessonEntity
import ru.granit.diary.core.storage.db.entity.PeriodEntity
import ru.granit.diary.core.storage.db.entity.PersonalHomeworkEntity
import ru.granit.diary.core.storage.db.entity.StudentEntity
import ru.granit.diary.core.storage.db.entity.TeacherEntity

private val storageJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Serializable
private data class AttachmentRecord(
    val id: String,
    val title: String,
    val url: String,
    val sizeBytes: Long? = null,
)

fun StudentEntity.toDomain(): Student = Student(
    id = id,
    fullName = fullName,
    shortName = shortName,
    className = className,
    schoolName = schoolName,
    providerId = providerId,
    extras = runCatching { storageJson.decodeFromString<Map<String, String>>(extrasJson) }
        .onFailure { ParseDiagnostics.report("StorageMappers", "student.extras", it) }
        .getOrDefault(emptyMap()),
)

fun Student.toEntity(): StudentEntity = StudentEntity(
    id = id,
    fullName = fullName,
    shortName = shortName,
    className = className,
    schoolName = schoolName,
    providerId = providerId,
    extrasJson = if (extras.isEmpty()) "{}" else storageJson.encodeToString(extras),
)

fun PeriodEntity.toDomain(): Period = Period(
    id = id,
    title = title,
    fullTitle = fullTitle,
    type = runCatching { PeriodType.valueOf(type) }
        .onFailure { ParseDiagnostics.report("StorageMappers", "period.type", it) }
        .getOrDefault(PeriodType.QUARTER),
    startDate = LocalDate.ofEpochDay(startDateEpochDay),
    endDate = LocalDate.ofEpochDay(endDateEpochDay),
    isCurrent = isCurrent,
)

fun Period.toEntity(studentId: String): PeriodEntity = PeriodEntity(
    id = id,
    studentId = studentId,
    title = title,
    fullTitle = fullTitle,
    type = type.name,
    startDateEpochDay = startDate.toEpochDay(),
    endDateEpochDay = endDate.toEpochDay(),
    isCurrent = isCurrent,
)

fun LessonEntity.toDomain(
    grades: List<Grade> = emptyList(),
    homework: Homework? = null,
): Lesson = Lesson(
    id = id,
    date = LocalDate.ofEpochDay(dateEpochDay),
    number = number,
    startTime = startTimeMinutes.takeIf { it in 0..1439 }?.let { LocalTime.ofSecondOfDay(it * 60L) },
    endTime = endTimeMinutes.takeIf { it in 0..1439 }?.let { LocalTime.ofSecondOfDay(it * 60L) },
    subjectId = subjectId,
    subjectName = subjectName,
    teacherName = teacherName,
    room = room,
    topic = topic,
    grades = grades,
    homework = homework,
    isCancelled = isCancelled,
)

fun Lesson.toEntity(studentId: String): LessonEntity = LessonEntity(
    id = id,
    studentId = studentId,
    dateEpochDay = date.toEpochDay(),
    number = number,
    startTimeMinutes = startTime?.let { it.hour * 60 + it.minute } ?: -1,
    endTimeMinutes = endTime?.let { it.hour * 60 + it.minute } ?: -1,
    subjectId = subjectId,
    subjectName = subjectName,
    teacherName = teacherName,
    room = room,
    topic = topic,
    isCancelled = isCancelled,
)

fun GradeEntity.toDomain(): Grade = Grade(
    id = id,
    subjectId = subjectId,
    subjectName = subjectName,
    lessonId = lessonId,
    date = LocalDate.ofEpochDay(dateEpochDay),
    value = value,
    rawValue = rawValue,
    weight = weight,
    workType = workType,
    comment = comment,
    periodId = periodId,
    isAttendanceMark = isAttendanceMark,
)

fun Grade.toEntity(studentId: String, fallbackPeriodId: String? = null): GradeEntity = GradeEntity(
    id = id,
    studentId = studentId,
    subjectId = subjectId,
    subjectName = subjectName,
    lessonId = lessonId,
    dateEpochDay = date.toEpochDay(),
    value = value,
    rawValue = rawValue,
    weight = weight,
    workType = workType,
    comment = comment,
    periodId = periodId ?: fallbackPeriodId,
    isAttendanceMark = isAttendanceMark,
)

fun FinalGradeEntity.toDomain(): FinalGrade = FinalGrade(
    subjectId = subjectId,
    subjectName = subjectName,
    periodId = periodId,
    value = value,
    rawValue = rawValue,
    date = dateEpochDay.takeIf { it > 0L }?.let(LocalDate::ofEpochDay),
    estimateTypeCode = estimateTypeCode.takeIf { it.isNotBlank() },
    estimateTypeName = estimateTypeName.takeIf { it.isNotBlank() },
)

fun FinalGrade.toEntity(studentId: String): FinalGradeEntity = FinalGradeEntity(
    studentId = studentId,
    subjectId = subjectId,
    subjectName = subjectName,
    periodId = periodId,
    value = value,
    rawValue = rawValue,
    estimateTypeCode = estimateTypeCode.orEmpty(),
    estimateTypeName = estimateTypeName.orEmpty(),
    dateEpochDay = date?.toEpochDay() ?: 0L,
)

fun HomeworkEntity.toDomain(isCompleted: Boolean): Homework = Homework(
    id = id,
    subjectId = subjectId,
    subjectName = subjectName,
    lessonId = lessonId,
    date = LocalDate.ofEpochDay(dateEpochDay),
    text = text,
    attachments = decodeAttachments(attachmentsJson),
    isCompleted = isCompleted,
    isPersonal = false,
)

fun Homework.toEntity(studentId: String): HomeworkEntity = HomeworkEntity(
    id = id,
    studentId = studentId,
    subjectId = subjectId,
    subjectName = subjectName,
    lessonId = lessonId,
    dateEpochDay = date.toEpochDay(),
    text = text,
    attachmentsJson = encodeAttachments(attachments),
)

fun PersonalHomeworkEntity.toDomain(isCompleted: Boolean): Homework = Homework(
    id = id,
    subjectId = subjectId,
    subjectName = subjectName,
    lessonId = null,
    date = LocalDate.ofEpochDay(dateEpochDay),
    text = text,
    attachments = emptyList(),
    isCompleted = isCompleted,
    isPersonal = true,
    isInProgress = isInProgress,
    isHighPriority = isHighPriority,
    seriesId = seriesId,
)

private fun encodeAttachments(items: List<Attachment>): String {
    if (items.isEmpty()) return "[]"
    val records = items.map { AttachmentRecord(it.id, it.title, it.url, it.sizeBytes) }
    return storageJson.encodeToString(records)
}

private fun decodeAttachments(json: String): List<Attachment> {
    if (json.isBlank() || json == "[]") return emptyList()
    return runCatching {
        storageJson.decodeFromString<List<AttachmentRecord>>(json)
            .map { Attachment(it.id, it.title, it.url, it.sizeBytes) }
    }.onFailure {
        ParseDiagnostics.report("StorageMappers", "homework.attachments", it)
    }.getOrDefault(emptyList())
}

fun TeacherEntity.toDomain(): Teacher = Teacher(
    id = id,
    fullName = fullName,
    positionName = positionName,
    subjects = runCatching { storageJson.decodeFromString<List<String>>(subjectsJson) }
        .onFailure { ParseDiagnostics.report("StorageMappers", "teacher.subjects", it) }
        .getOrDefault(emptyList()),
)

fun Teacher.toEntity(studentId: String): TeacherEntity = TeacherEntity(
    id = id,
    studentId = studentId,
    fullName = fullName,
    positionName = positionName,
    subjectsJson = storageJson.encodeToString(subjects),
)
