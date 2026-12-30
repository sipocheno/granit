package ru.granit.diary.provider.spb.api

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.contract.DiaryRemoteSource
import ru.granit.diary.core.model.contract.DiaryResult
import ru.granit.diary.core.model.contract.SessionStorage
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.PeriodType
import ru.granit.diary.core.model.entity.Student
import ru.granit.diary.core.model.entity.Teacher
import ru.granit.diary.provider.spb.SpbExtraKeys
import ru.granit.diary.provider.spb.mapper.SpbMappers
import ru.granit.diary.provider.spb.session.SessionExpiredDetector
import ru.granit.diary.provider.spb.session.SpbCookieRotator
import ru.granit.diary.provider.spb.session.SpbSessionConfig

/**
 * Нативный HTTP-клиент портала dnevnik2.petersburgedu.ru на базе Ktor + OkHttp.
 * Использует проверенные по HAR-дампу эндпоинты:
 * - /api/group/group/get-list-period (identity.id)
 * - /api/journal/subject/list-studied
 * - /api/journal/lesson/list-by-dates (с пагинацией и фильтром education_ids)
 * - /api/journal/schedule/list-by-education
 * - /api/journal/lesson/list-by-education
 * - /api/journal/estimate/table (с пагинацией и p_estimate_types[]=23..35 для итоговых)
 */
class SpbApiClient internal constructor(
    private val sessionStorage: SessionStorage,
    private val httpClient: HttpClient,
) : DiaryRemoteSource {

    constructor(sessionStorage: SessionStorage) : this(
        sessionStorage = sessionStorage,
        httpClient = defaultHttpClient(),
    )

    private val educationToGroupId = ConcurrentHashMap<String, String>()
    private val subjectNamesCache = ConcurrentHashMap<String, Map<String, String>>()
    private val teachersBySubjectCache = ConcurrentHashMap<String, Map<String, String>>()

    override suspend fun fetchStudents(): DiaryResult<List<Student>> {
        val result = executeJsonGet(
            path = SpbEndpoints.RELATED_STUDENTS,
            params = listOf("p_page" to "1"),
            parser = SpbMappers::parseStudentsJson,
        )
        if (result is DiaryResult.Success) {
            result.data.forEach { st ->
                val groupId = st.extras[SpbExtraKeys.GROUP_ID].orEmpty()
                if (groupId.isNotBlank()) {
                    educationToGroupId[st.id] = groupId
                }
            }
        }
        return result
    }

    override suspend fun checkSession(): DiaryResult<Boolean> {
        val result = executeJsonGet(
            path = SpbEndpoints.RELATED_STUDENTS,
            params = listOf("p_page" to "1"),
            parser = { raw -> SpbMappers.parseStudentsJson(raw) },
        )
        return when (result) {
            is DiaryResult.Success -> DiaryResult.Success(true)
            is DiaryResult.Failure -> DiaryResult.Failure(result.error)
        }
    }

    override suspend fun fetchTeachers(studentId: String): DiaryResult<List<Teacher>> =
        executeJsonGet(
            path = SpbEndpoints.TEACHERS_LIST,
            params = listOf(
                "p_page" to "1",
                "p_educations[]" to studentId,
            ),
            parser = SpbMappers::parseTeachersListJson,
        )

    override suspend fun fetchPeriods(studentId: String): DiaryResult<List<Period>> {
        val groupId = resolveGroupId(studentId)
        if (!groupId.isNullOrBlank()) {
            val allPeriods = mutableListOf<Period>()
            var page = 1
            var totalPages = 1
            while (page <= totalPages && page <= MAX_PERIOD_PAGES) {
                var pageTotal = 1
                val result = executeJsonGet(
                    path = SpbEndpoints.PERIODS,
                    params = listOf(
                        "p_group_ids[]" to groupId,
                        "p_page" to page.toString(),
                    ),
                    parser = { raw ->
                        pageTotal = SpbMappers.extractTotalPages(raw)
                        SpbMappers.parsePeriodsJson(raw)
                    },
                )
                when (result) {
                    is DiaryResult.Success -> {
                        allPeriods += result.data
                        totalPages = pageTotal
                    }
                    is DiaryResult.Failure -> {
                        if (result.error is DiaryError.SessionExpired) return result
                        break
                    }
                }
                page++
            }
            if (allPeriods.isNotEmpty()) {
                return DiaryResult.Success(allPeriods.distinctBy { it.id })
            }
        }
        return DiaryResult.Success(buildFallbackPeriods(LocalDate.now()))
    }

    override suspend fun fetchSchedule(
        studentId: String,
        from: LocalDate,
        to: LocalDate,
    ): DiaryResult<List<Lesson>> {
        val groupId = resolveGroupId(studentId)
        val subjectNames = if (!groupId.isNullOrBlank()) {
            loadSubjectNames(studentId, groupId)
        } else {
            emptyMap()
        }
        val teachersBySubject = loadTeachersBySubject(studentId)

        val (lessonsByDates, datesSessionExpired) = if (!groupId.isNullOrBlank()) {
            fetchLessonsByDatesPaginated(studentId, groupId, from, to, subjectNames, teachersBySubject)
        } else {
            emptyList<Lesson>() to false
        }

        val eduParams = listOf(
            "p_page" to "1",
            "p_datetime_from" to SpbEndpoints.formatDateTimeStart(from),
            "p_datetime_to" to SpbEndpoints.formatDateTimeEnd(to),
            "p_educations[]" to studentId,
        )

        val scheduleResult = executeJsonGet(
            path = SpbEndpoints.SCHEDULE_BY_EDUCATION,
            params = eduParams,
            parser = { raw ->
                SpbMappers.parseScheduleJson(
                    raw = raw,
                    studentId = studentId,
                    subjectNames = subjectNames,
                    teachersBySubject = teachersBySubject,
                )
            },
        )
        val lessonsEduResult = executeJsonGet(
            path = SpbEndpoints.LESSONS_BY_EDUCATION,
            params = eduParams,
            parser = { raw ->
                SpbMappers.parseScheduleJson(
                    raw = raw,
                    studentId = studentId,
                    subjectNames = subjectNames,
                    teachersBySubject = teachersBySubject,
                )
            },
        )

        val scheduleList = scheduleResult.getOrNull().orEmpty()
        val lessonsList = lessonsByDates + lessonsEduResult.getOrNull().orEmpty()

        if (scheduleList.isNotEmpty() || lessonsList.isNotEmpty()) {
            return DiaryResult.Success(
                SpbMappers.mergeScheduleAndLessons(schedule = scheduleList, lessons = lessonsList),
            )
        }

        return when {
            datesSessionExpired -> DiaryResult.Failure(DiaryError.SessionExpired)
            scheduleResult is DiaryResult.Failure && scheduleResult.error is DiaryError.SessionExpired -> scheduleResult
            lessonsEduResult is DiaryResult.Failure && lessonsEduResult.error is DiaryError.SessionExpired -> lessonsEduResult
            scheduleResult is DiaryResult.Success || lessonsEduResult is DiaryResult.Success -> DiaryResult.Success(emptyList())
            lessonsEduResult is DiaryResult.Failure -> lessonsEduResult
            else -> scheduleResult
        }
    }

    override suspend fun fetchGrades(
        studentId: String,
        periodId: String,
        from: LocalDate,
        to: LocalDate,
    ): DiaryResult<List<Grade>> {
        val allGrades = mutableListOf<Grade>()
        val dateFrom = SpbEndpoints.formatDate(from)
        val dateTo = SpbEndpoints.formatDate(to)
        var page = 1
        var totalPages = 1

        while (page <= totalPages && page <= 20) {
            val result = executeJsonGet(
                path = SpbEndpoints.ESTIMATES_TABLE,
                params = listOf(
                    "p_educations[]" to studentId,
                    "p_date_from" to dateFrom,
                    "p_date_to" to dateTo,
                    "p_limit" to SpbEndpoints.MARKS_LIMIT,
                    "p_page" to page.toString(),
                ),
                parser = { raw ->
                    Pair(
                        SpbMappers.extractTotalPages(raw),
                        SpbMappers.parseGradesJson(raw = raw, fallbackPeriodId = periodId, studentId = studentId),
                    )
                },
            )
            when (result) {
                is DiaryResult.Success -> {
                    totalPages = result.data.first
                    allGrades += result.data.second
                }
                is DiaryResult.Failure -> {
                    // Не возвращаем неполный список при ошибке пагинации, чтобы DiaryRepository
                    // не удалил существующие оценки периода из локального кэша Room.
                    return result
                }
            }
            page++
        }
        return DiaryResult.Success(allGrades.distinctBy { it.id })
    }

    override suspend fun fetchFinalGrades(
        studentId: String,
        periodId: String,
        from: LocalDate?,
        to: LocalDate?,
    ): DiaryResult<List<FinalGrade>> {
        val isRealNumericPeriodId = periodId.all { it.isDigit() } && periodId.isNotBlank()
        val baseParams = buildList {
            add("p_educations[]" to studentId)
            add("p_limit" to SpbEndpoints.MARKS_LIMIT)
            add("p_page" to "1")
            SpbEndpoints.FINAL_ESTIMATE_TYPE_IDS.forEach { add("p_estimate_types[]" to it) }
            if (isRealNumericPeriodId) {
                add("p_periods[]" to periodId)
            } else if (from != null && to != null) {
                add("p_date_from" to SpbEndpoints.formatDate(from))
                add("p_date_to" to SpbEndpoints.formatDate(to))
            } else {
                val today = LocalDate.now()
                val yearStart = if (today.monthValue >= 9) LocalDate.of(today.year, 9, 1) else LocalDate.of(today.year - 1, 9, 1)
                add("p_date_from" to SpbEndpoints.formatDate(yearStart))
                add("p_date_to" to SpbEndpoints.formatDate(today))
            }
        }
        return executeJsonGet(
            path = SpbEndpoints.ESTIMATES_TABLE,
            params = baseParams,
            parser = { raw -> SpbMappers.parseFinalGradesJson(raw, fallbackPeriodId = periodId) },
        )
    }

    override suspend fun fetchYearlyFinalGrades(
        studentId: String,
    ): DiaryResult<List<FinalGrade>> {
        val allFinals = mutableListOf<FinalGrade>()
        var page = 1
        var totalPages = 1
        while (page <= totalPages && page <= 10) {
            var pageTotal = 1
            val params = buildList {
                add("p_educations[]" to studentId)
                add("p_limit" to SpbEndpoints.MARKS_LIMIT)
                add("p_page" to page.toString())
                SpbEndpoints.YEARLY_FINAL_ESTIMATE_TYPE_IDS.forEach { add("p_estimate_types[]" to it) }
            }
            val result = executeJsonGet(
                path = SpbEndpoints.ESTIMATES_TABLE,
                params = params,
                parser = { raw ->
                    pageTotal = SpbMappers.extractTotalPages(raw)
                    SpbMappers.parseFinalGradesJson(raw, fallbackPeriodId = "arch_unknown_year")
                },
            )
            when (result) {
                is DiaryResult.Success -> {
                    totalPages = pageTotal
                    allFinals += result.data
                }
                is DiaryResult.Failure -> {
                    return if (page > 1 && allFinals.isNotEmpty()) {
                        DiaryResult.Failure(
                            DiaryError.Unknown(
                                "Не удалось загрузить страницу $page из $totalPages архива итоговых оценок",
                            ),
                        )
                    } else {
                        result
                    }
                }
            }
            page++
        }
        return DiaryResult.Success(
            allFinals.distinctBy { Triple(it.periodId, it.subjectId, it.estimateTypeCode.orEmpty()) },
        )
    }

    override suspend fun fetchHomework(
        studentId: String,
        from: LocalDate,
        to: LocalDate,
    ): DiaryResult<List<Homework>> =
        executeJsonGet(
            path = SpbEndpoints.LESSONS_BY_EDUCATION,
            params = listOf(
                "p_limit" to SpbEndpoints.PAGE_LIMIT,
                "p_page" to "1",
                "p_datetime_from" to SpbEndpoints.formatDateTimeStart(from),
                "p_datetime_to" to SpbEndpoints.formatDateTimeEnd(to),
                "p_educations[]" to studentId,
            ),
            parser = { raw -> SpbMappers.parseHomeworkJson(raw, studentId = studentId) },
        )

    private suspend fun resolveGroupId(studentId: String): String? {
        educationToGroupId[studentId]?.takeIf { it.isNotBlank() }?.let { return it }
        fetchStudents()
        return educationToGroupId[studentId]?.takeIf { it.isNotBlank() }
    }

    private suspend fun loadSubjectNames(studentId: String, groupId: String): Map<String, String> {
        subjectNamesCache[groupId]?.let { return it }
        val result = executeJsonGet(
            path = SpbEndpoints.SUBJECTS_STUDIED,
            params = listOf(
                "p_limit" to SpbEndpoints.PAGE_LIMIT,
                "p_page" to "1",
                "p_educations[]" to studentId,
                "p_groups[]" to groupId,
            ),
            parser = SpbMappers::parseSubjectsMapJson,
        )
        val map = result.getOrNull().orEmpty()
        if (map.isNotEmpty()) {
            subjectNamesCache[groupId] = map
        }
        return map
    }

    private suspend fun loadTeachersBySubject(studentId: String): Map<String, String> {
        teachersBySubjectCache[studentId]?.let { return it }
        val result = executeJsonGet(
            path = SpbEndpoints.TEACHERS_LIST,
            params = listOf(
                "p_page" to "1",
                "p_educations[]" to studentId,
            ),
            parser = SpbMappers::parseTeachersBySubjectJson,
        )
        val map = result.getOrNull().orEmpty()
        if (map.isNotEmpty()) {
            teachersBySubjectCache[studentId] = map
        }
        return map
    }

    private suspend fun fetchLessonsByDatesPaginated(
        studentId: String,
        groupId: String,
        from: LocalDate,
        to: LocalDate,
        subjectNames: Map<String, String>,
        teachersBySubject: Map<String, String>,
    ): Pair<List<Lesson>, Boolean> {
        val collected = mutableListOf<Lesson>()
        var sessionExpired = false
        var page = 1
        var totalPages = 1
        while (page <= totalPages && page <= 10) {
            val result = executeJsonGet(
                path = SpbEndpoints.LESSONS_BY_DATES,
                params = listOf(
                    "p_groups[]" to groupId,
                    "p_educations[]" to studentId,
                    "p_datetime_from" to SpbEndpoints.formatDateTimeStart(from),
                    "p_datetime_to" to SpbEndpoints.formatDateTimeEnd(to),
                    "p_limit" to SpbEndpoints.PAGE_LIMIT,
                    "p_page" to page.toString(),
                ),
                parser = { raw ->
                    Pair(
                        SpbMappers.extractTotalPages(raw),
                        SpbMappers.parseScheduleJson(
                            raw = raw,
                            studentId = studentId,
                            subjectNames = subjectNames,
                            teachersBySubject = teachersBySubject,
                        ),
                    )
                },
            )
            when (result) {
                is DiaryResult.Success -> {
                    totalPages = result.data.first
                    collected += result.data.second
                }
                is DiaryResult.Failure -> {
                    if (result.error is DiaryError.SessionExpired) {
                        sessionExpired = true
                    }
                    break
                }
            }
            page++
        }
        return collected to sessionExpired
    }

    private fun buildFallbackPeriods(today: LocalDate): List<Period> {
        val yearStart = if (today.monthValue >= 9) today.year else today.year - 1
        val q1 = Period("q1", "1 четв.", "1 четверть", PeriodType.QUARTER, LocalDate.of(yearStart, 9, 1), LocalDate.of(yearStart, 10, 31))
        val q2 = Period("q2", "2 четв.", "2 четверть", PeriodType.QUARTER, LocalDate.of(yearStart, 11, 1), LocalDate.of(yearStart, 12, 31))
        val q3 = Period("q3", "3 четв.", "3 четверть", PeriodType.QUARTER, LocalDate.of(yearStart + 1, 1, 1), LocalDate.of(yearStart + 1, 3, 31))
        val q4 = Period("q4", "4 четв.", "4 четверть", PeriodType.QUARTER, LocalDate.of(yearStart + 1, 4, 1), LocalDate.of(yearStart + 1, 5, 31))
        val h1 = Period("h1", "1 полуг.", "1 полугодие", PeriodType.SEMESTER, q1.startDate, q2.endDate)
        val h2 = Period("h2", "2 полуг.", "2 полугодие", PeriodType.SEMESTER, q3.startDate, q4.endDate)
        val yr = Period("year", "Год", "Учебный год", PeriodType.YEAR, q1.startDate, q4.endDate)
        val fallbackCurrent = if (today.monthValue in 6..8) q4 else q1
        val current = listOf(q1, q2, q3, q4).firstOrNull { !today.isBefore(it.startDate) && !today.isAfter(it.endDate) } ?: fallbackCurrent
        return listOf(q1, q2, q3, q4, h1, h2, yr).map { it.copy(isCurrent = it.id == current.id) }
    }

    private suspend fun <T> executeJsonGet(
        path: String,
        params: List<Pair<String, String>>,
        parser: (String) -> T,
        retriedAfterRotation: Boolean = false,
    ): DiaryResult<T> {
        val session = sessionStorage.getSession()
        if (session == null || (!session.isDemoMode && session.cookies.isEmpty())) {
            return DiaryResult.Failure(DiaryError.SessionExpired)
        }

        val response: HttpResponse = try {
            val headers = SpbSessionConfig.buildDefaultHeaders(session.cookies, session.userAgent)
            httpClient.get("${SpbSessionConfig.BASE_URL}$path") {
                headers.forEach { (key, value) -> header(key, value) }
                params.forEach { (key, value) -> parameter(key, value) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            return DiaryResult.Failure(DiaryError.NetworkUnavailable)
        } catch (e: Exception) {
            return DiaryResult.Failure(DiaryError.Unknown(e.message))
        }

        // Потокобезопасное скользящее обновление кук сессии (X-JWT-Token, sso-key) из Set-Cookie
        val rotated = SpbCookieRotator.persist(sessionStorage, response.headers.getAll(HttpHeaders.SetCookie).orEmpty())

        val bodyText = try {
            response.bodyAsText()
        } catch (_: IOException) {
            return DiaryResult.Failure(DiaryError.NetworkUnavailable)
        }

        val detectedError = SessionExpiredDetector.detectHttpError(
            statusCode = response.status.value,
            locationHeader = response.headers[HttpHeaders.Location],
            contentType = response.headers[HttpHeaders.ContentType],
            bodyPreview = bodyText,
        )
        if (detectedError != null) {
            if (detectedError is DiaryError.SessionExpired && rotated && !retriedAfterRotation) {
                return executeJsonGet(path, params, parser, retriedAfterRotation = true)
            }
            return DiaryResult.Failure(detectedError)
        }

        if (response.status.value !in 200..299) {
            return DiaryResult.Failure(
                DiaryError.Unknown("Ошибка портала (HTTP ${response.status.value})"),
            )
        }

        return try {
            DiaryResult.Success(parser(bodyText))
        } catch (e: SerializationException) {
            DiaryResult.Failure(DiaryError.ParseError(e.message))
        } catch (e: IllegalArgumentException) {
            DiaryResult.Failure(DiaryError.ParseError(e.message))
        }
    }

    companion object {
        private const val MAX_PERIOD_PAGES = 5

        fun defaultHttpClient(): HttpClient = HttpClient(OkHttp) {
            followRedirects = false
            expectSuccess = false
            engine {
                config {
                    followRedirects(false)
                    followSslRedirects(false)
                    connectTimeout(15, TimeUnit.SECONDS)
                    readTimeout(20, TimeUnit.SECONDS)
                }
            }
            install(ContentNegotiation) {
                json(SpbMappers.json)
            }
        }
    }
}
