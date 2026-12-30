package ru.granit.diary.provider.spb.mapper

import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.json.Json
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.Student
import ru.granit.diary.core.model.entity.Teacher

/**
 * Фасад над доменными мапперами JSON API дневника СПб (`dnevnik2.petersburgedu.ru`):
 * [SpbStudentMapper], [SpbScheduleMapper], [SpbGradesMapper], [SpbHomeworkMapper].
 */
internal object SpbMappers {
    val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    fun parseStudentsJson(raw: String): List<Student> =
        SpbStudentMapper.parseStudentsJson(raw)

    fun parseSubjectsMapJson(raw: String): Map<String, String> =
        SpbStudentMapper.parseSubjectsMapJson(raw)

    fun extractTotalPages(raw: String): Int =
        SpbStudentMapper.extractTotalPages(raw)

    fun parsePeriodsJson(raw: String): List<Period> =
        SpbStudentMapper.parsePeriodsJson(raw)

    fun parseTeachersListJson(raw: String): List<Teacher> =
        SpbStudentMapper.parseTeachersListJson(raw)

    fun parseTeachersBySubjectJson(raw: String): Map<String, String> =
        SpbStudentMapper.parseTeachersBySubjectJson(raw)

    fun parseScheduleJson(
        raw: String,
        studentId: String = "",
        subjectNames: Map<String, String> = emptyMap(),
        teachersBySubject: Map<String, String> = emptyMap(),
    ): List<Lesson> = SpbScheduleMapper.parseScheduleJson(raw, studentId, subjectNames, teachersBySubject)

    fun mergeScheduleAndLessons(schedule: List<Lesson>, lessons: List<Lesson>): List<Lesson> =
        SpbScheduleMapper.mergeScheduleAndLessons(schedule, lessons)

    fun parseGradesJson(
        raw: String,
        fallbackPeriodId: String? = null,
        studentId: String = "",
    ): List<Grade> = SpbGradesMapper.parseGradesJson(raw, fallbackPeriodId, studentId)

    fun parseFinalGradesJson(raw: String, fallbackPeriodId: String): List<FinalGrade> =
        SpbGradesMapper.parseFinalGradesJson(raw, fallbackPeriodId)

    fun parseHomeworkJson(raw: String, studentId: String = ""): List<Homework> =
        SpbHomeworkMapper.parseHomeworkJson(raw, studentId)

    internal fun parseDate(raw: String?): LocalDate? = SpbDateParser.parseDate(raw)
    internal fun parseTime(raw: String?): LocalTime? = SpbDateParser.parseTime(raw)
}
