package ru.granit.diary.core.model.contract

import java.time.LocalDate
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.Student
import ru.granit.diary.core.model.entity.Teacher

/**
 * Контракт удалённого источника данных дневника.
 * Реализация для каждого портала изолирована в соответствующем модуле `:provider:<id>`.
 */
interface DiaryRemoteSource {
    suspend fun fetchStudents(): DiaryResult<List<Student>>

    suspend fun fetchTeachers(studentId: String): DiaryResult<List<Teacher>> =
        DiaryResult.Success(emptyList())

    suspend fun fetchPeriods(studentId: String): DiaryResult<List<Period>>

    suspend fun fetchSchedule(
        studentId: String,
        from: LocalDate,
        to: LocalDate,
    ): DiaryResult<List<Lesson>>

    suspend fun fetchGrades(
        studentId: String,
        periodId: String,
        from: LocalDate,
        to: LocalDate,
    ): DiaryResult<List<Grade>>

    suspend fun fetchFinalGrades(
        studentId: String,
        periodId: String,
        from: LocalDate? = null,
        to: LocalDate? = null,
    ): DiaryResult<List<FinalGrade>>

    /**
     * Загружает годовые, экзаменационные и итоговые оценки за все прошлые и текущий учебные годы.
     */
    suspend fun fetchYearlyFinalGrades(
        studentId: String,
    ): DiaryResult<List<FinalGrade>> = DiaryResult.Success(emptyList())

    suspend fun fetchHomework(
        studentId: String,
        from: LocalDate,
        to: LocalDate,
    ): DiaryResult<List<Homework>>

    /**
     * Лёгкая проверка валидности текущей сессии (без загрузки всего расписания).
     * Возвращает `Success(true)` если сессия активна, `Failure(SessionExpired)` если истекла.
     */
    suspend fun checkSession(): DiaryResult<Boolean> =
        when (val result = fetchStudents()) {
            is DiaryResult.Success -> DiaryResult.Success(true)
            is DiaryResult.Failure -> DiaryResult.Failure(result.error)
        }
}
