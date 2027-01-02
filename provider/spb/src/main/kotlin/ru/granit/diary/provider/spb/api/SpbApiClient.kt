package ru.granit.diary.provider.spb.api

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.prepareGet
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readBuffer
import kotlinx.io.readByteArray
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
import ru.granit.diary.core.model.contract.PortalIds
import ru.granit.diary.core.model.contract.SessionStorage
import ru.granit.diary.core.model.contract.SessionCredentials
import ru.granit.diary.core.model.contract.ValidatedSession
import kotlinx.coroutines.flow.MutableStateFlow
import ru.granit.diary.core.model.contract.map
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.Student
import ru.granit.diary.core.model.entity.Teacher
import ru.granit.diary.provider.spb.SpbExtraKeys
import ru.granit.diary.provider.spb.mapper.SpbGradesMapper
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

    private class Directory {
        val educationToGroupId = ConcurrentHashMap<String, String>()
        val subjectNamesCache = ConcurrentHashMap<String, Map<String, String>>()
        val teachersBySubjectCache = ConcurrentHashMap<String, Map<String, String>>()
    }

    @Volatile
    private var directory = Directory()

    suspend fun validateSession(candidate: SessionCredentials): DiaryResult<ValidatedSession> {
        val stamped = SpbCookieRotator.assignSessionId(candidate)
        val temporary = object : SessionStorage {
            override val sessionFlow = MutableStateFlow<SessionCredentials?>(stamped)
            override suspend fun getSession() = sessionFlow.value
            override suspend fun saveSession(session: SessionCredentials) { sessionFlow.value = session }
            override suspend fun compareAndSet(expected: SessionCredentials?, replacement: SessionCredentials?) =
                sessionFlow.compareAndSet(expected, replacement)
            override suspend fun updateSelectedStudent(studentId: String) {
                sessionFlow.value = sessionFlow.value?.copy(selectedStudentId = studentId)
            }
            override suspend fun clearSession() { sessionFlow.value = null }
        }
        val result = SpbApiClient(temporary, httpClient).fetchStudents()
        if (result is DiaryResult.Success) clearDirectoryCache()
        return result.map { ValidatedSession(requireNotNull(temporary.getSession()), it) }
    }

    @Synchronized
    internal fun clearDirectoryCache() {
        directory = Directory()
    }

    override suspend fun fetchStudents(): DiaryResult<List<Student>> =
        refreshStudents(directory, Directory())

    private suspend fun refreshStudents(previous: Directory, updated: Directory): DiaryResult<List<Student>> {
        val result = fetchPages(SpbEndpoints.RELATED_STUDENTS, emptyList(), SpbMappers::parseStudentsJson)
        if (result is DiaryResult.Success) {
            result.data.forEach { student ->
                student.extras[SpbExtraKeys.GROUP_ID]?.let { updated.educationToGroupId[student.id] = it }
            }
            synchronized(this) {
                if (directory === previous) directory = updated
            }
        }
        return result
    }

    override suspend fun checkSession(): DiaryResult<Boolean> =
        fetchStudents().map { it.isNotEmpty() }

    override suspend fun fetchTeachers(studentId: String): DiaryResult<List<Teacher>> =
        fetchPages(
            SpbEndpoints.TEACHERS_LIST,
            listOf("p_educations[]" to studentId),
            SpbMappers::parseTeachersListJson,
        )

    override suspend fun fetchPeriods(studentId: String): DiaryResult<List<Period>> {
        val group = resolveGroupId(studentId)
        if (group is DiaryResult.Failure) return group
        val groupId = group.getOrNull()?.second ?: return DiaryResult.Failure(DiaryError.ParseError("Нет учебной группы"))
        return fetchPages(
            SpbEndpoints.PERIODS,
            listOf("p_group_ids[]" to groupId),
            SpbMappers::parsePeriodsJson,
        ).map { it.distinctBy(Period::id) }
    }

    override suspend fun fetchSchedule(
        studentId: String,
        from: LocalDate,
        to: LocalDate,
    ): DiaryResult<List<Lesson>> {
        val group = resolveGroupId(studentId)
        if (group is DiaryResult.Failure) return group
        val (cache, groupId) = requireNotNull(group.getOrNull())
        val subjects = if (groupId == null) emptyMap() else loadSubjectNames(studentId, groupId, cache)
        val teachers = loadTeachersBySubject(studentId, cache)
        val params = lessonParams(studentId, from, to)

        fun parse(raw: String) = SpbMappers.parseScheduleJson(raw, studentId, subjects, teachers)

        val byDates = if (groupId != null) {
            fetchPages(SpbEndpoints.LESSONS_BY_DATES, params + ("p_groups[]" to groupId), ::parse)
        } else {
            DiaryResult.Success(emptyList())
        }
        if (byDates is DiaryResult.Failure) return byDates
        val schedule = fetchPages(SpbEndpoints.SCHEDULE_BY_EDUCATION, params, ::parse)
        if (schedule is DiaryResult.Failure) return schedule
        val lessons = fetchPages(SpbEndpoints.LESSONS_BY_EDUCATION, params, ::parse)
        if (lessons is DiaryResult.Failure) return lessons
        return DiaryResult.Success(
            SpbMappers.mergeScheduleAndLessons(
                schedule = schedule.getOrNull().orEmpty(),
                lessons = byDates.getOrNull().orEmpty() + lessons.getOrNull().orEmpty(),
            ),
        )
    }

    override suspend fun fetchGrades(
        studentId: String,
        periodId: String,
        from: LocalDate,
        to: LocalDate,
    ): DiaryResult<List<Grade>> {
        val occurrences = mutableMapOf<String, Int>()
        return fetchPages(
            SpbEndpoints.ESTIMATES_TABLE,
            listOf(
                "p_educations[]" to studentId,
                "p_date_from" to SpbEndpoints.formatDate(from),
                "p_date_to" to SpbEndpoints.formatDate(to),
                "p_limit" to SpbEndpoints.MARKS_LIMIT,
            ),
        ) { raw -> SpbGradesMapper.parseGradesJson(raw, periodId, studentId, occurrences) }
            .map { it.distinctBy(Grade::id) }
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
            SpbEndpoints.FINAL_ESTIMATE_TYPE_IDS.forEach { add("p_estimate_types[]" to it) }
            if (isRealNumericPeriodId) {
                add("p_periods[]" to periodId)
            } else if (from != null && to != null) {
                add("p_date_from" to SpbEndpoints.formatDate(from))
                add("p_date_to" to SpbEndpoints.formatDate(to))
            } else {
                val today = LocalDate.now(SpbSessionConfig.MOSCOW_ZONE)
                val yearStart = if (today.monthValue >= 9) LocalDate.of(today.year, 9, 1) else LocalDate.of(today.year - 1, 9, 1)
                add("p_date_from" to SpbEndpoints.formatDate(yearStart))
                add("p_date_to" to SpbEndpoints.formatDate(today))
            }
        }
        return fetchPages(
            path = SpbEndpoints.ESTIMATES_TABLE,
            params = baseParams,
            parser = { raw -> SpbMappers.parseFinalGradesJson(raw, fallbackPeriodId = periodId) },
        )
    }

    override suspend fun fetchYearlyFinalGrades(studentId: String): DiaryResult<List<FinalGrade>> =
        fetchPages(
            SpbEndpoints.ESTIMATES_TABLE,
            buildList {
                add("p_educations[]" to studentId)
                add("p_limit" to SpbEndpoints.MARKS_LIMIT)
                SpbEndpoints.YEARLY_FINAL_ESTIMATE_TYPE_IDS.forEach { add("p_estimate_types[]" to it) }
            },
        ) { raw -> SpbMappers.parseFinalGradesJson(raw, "arch_unknown_year") }
            .map { it.distinctBy { grade -> Triple(grade.periodId, grade.subjectId, grade.estimateTypeCode) } }

    override suspend fun fetchHomework(
        studentId: String,
        from: LocalDate,
        to: LocalDate,
    ): DiaryResult<List<Homework>> =
        fetchPages(SpbEndpoints.LESSONS_BY_EDUCATION, lessonParams(studentId, from, to)) { raw ->
            SpbMappers.parseHomeworkJson(raw, studentId)
        }.map { it.distinctBy(Homework::id) }

    private fun lessonParams(studentId: String, from: LocalDate, to: LocalDate) = listOf(
        "p_limit" to SpbEndpoints.PAGE_LIMIT,
        "p_datetime_from" to SpbEndpoints.formatDateTimeStart(from),
        "p_datetime_to" to SpbEndpoints.formatDateTimeEnd(to),
        "p_educations[]" to studentId,
    )

    private suspend fun resolveGroupId(studentId: String): DiaryResult<Pair<Directory, String?>> {
        val cache = directory
        cache.educationToGroupId[studentId]?.let { return DiaryResult.Success(cache to it) }
        val updated = Directory()
        return refreshStudents(cache, updated).map { updated to updated.educationToGroupId[studentId] }
    }

    private suspend fun loadSubjectNames(studentId: String, groupId: String, cache: Directory): Map<String, String> {
        cache.subjectNamesCache[groupId]?.let { return it }
        val result = fetchPages(
            SpbEndpoints.SUBJECTS_STUDIED,
            listOf(
                "p_limit" to SpbEndpoints.PAGE_LIMIT,
                "p_educations[]" to studentId,
                "p_groups[]" to groupId,
            ),
        ) { raw -> SpbMappers.parseSubjectsMapJson(raw).entries.toList() }
        val map = result.getOrNull().orEmpty().associate { it.key to it.value }
        if (map.isNotEmpty()) cache.subjectNamesCache[groupId] = map
        return map
    }

    private suspend fun loadTeachersBySubject(studentId: String, cache: Directory): Map<String, String> {
        cache.teachersBySubjectCache[studentId]?.let { return it }
        val result = fetchPages(
            SpbEndpoints.TEACHERS_LIST,
            listOf("p_educations[]" to studentId),
        ) { raw -> SpbMappers.parseTeachersBySubjectJson(raw).entries.toList() }
        val map = result.getOrNull().orEmpty().associate { it.key to it.value }
        if (map.isNotEmpty()) cache.teachersBySubjectCache[studentId] = map
        return map
    }

    private suspend fun <T> fetchPages(
        path: String,
        params: List<Pair<String, String>>,
        parser: (String) -> List<T>,
    ): DiaryResult<List<T>> {
        val collected = mutableListOf<T>()
        var totalPages = 1
        var page = 1
        while (page <= totalPages) {
            val result = executeJsonGet(path, params + ("p_page" to page.toString())) { raw ->
                SpbMappers.extractTotalPages(raw) to parser(raw)
            }
            when (result) {
                is DiaryResult.Failure -> return result
                is DiaryResult.Success -> {
                    val (pages, items) = result.data
                    if (pages > MAX_PAGES || (page > 1 && pages != totalPages)) {
                        return DiaryResult.Failure(DiaryError.ParseError("Неполный ответ портала"))
                    }
                    totalPages = pages
                    collected += items
                }
            }
            page++
        }
        return DiaryResult.Success(collected)
    }

    private suspend fun <T> executeJsonGet(
        path: String,
        params: List<Pair<String, String>>,
        retriedAfterRotation: Boolean = false,
        parser: (String) -> T,
    ): DiaryResult<T> {
        val session = sessionStorage.getSession()
        if (session == null || session.resolvedProviderId != PortalIds.SPB || session.cookies.isEmpty()) {
            return DiaryResult.Failure(DiaryError.SessionExpired)
        }

        val (response, bodyText) = try {
            val headers = SpbSessionConfig.buildDefaultHeaders(session.cookies, session.userAgent)
            httpClient.prepareGet("${SpbSessionConfig.BASE_URL}$path") {
                headers.forEach { (key, value) -> header(key, value) }
                params.forEach { (key, value) -> parameter(key, value) }
            }.execute { response ->
                response to response.readBoundedBytes(MAX_JSON_BYTES).toString(Charsets.UTF_8)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: OversizedResponse) {
            return DiaryResult.Failure(DiaryError.ParseError("Ответ портала слишком большой"))
        } catch (_: IOException) {
            return DiaryResult.Failure(DiaryError.NetworkUnavailable)
        } catch (_: Exception) {
            return DiaryResult.Failure(DiaryError.Unknown("Ошибка запроса к порталу"))
        }

        // Потокобезопасное скользящее обновление кук сессии (X-JWT-Token, sso-key) из Set-Cookie
        val rotated = SpbCookieRotator.persist(sessionStorage, session, response.headers.getAll(HttpHeaders.SetCookie).orEmpty())

        val detectedError = SessionExpiredDetector.detectHttpError(
            statusCode = response.status.value,
            locationHeader = response.headers[HttpHeaders.Location],
            contentType = response.headers[HttpHeaders.ContentType],
            bodyPreview = bodyText,
        )
        if (detectedError != null) {
            if (detectedError is DiaryError.SessionExpired && !retriedAfterRotation) {
                val latest = sessionStorage.getSession()
                val sessionUpdated = latest != null &&
                    latest.resolvedProviderId == PortalIds.SPB &&
                    latest.cookies.isNotEmpty() &&
                    latest.cookies != session.cookies
                if (rotated || sessionUpdated) {
                    return executeJsonGet(path, params, retriedAfterRotation = true, parser = parser)
                }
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
        } catch (_: SerializationException) {
            DiaryResult.Failure(DiaryError.ParseError("Некорректный ответ портала"))
        } catch (_: IllegalArgumentException) {
            DiaryResult.Failure(DiaryError.ParseError("Некорректный ответ портала"))
        }
    }

    companion object {
        private const val MAX_PAGES = 100
        private const val MAX_JSON_BYTES = 8 * 1024 * 1024L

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

internal class OversizedResponse : IOException()

internal suspend fun HttpResponse.readBoundedBytes(limit: Long): ByteArray {
    val bytes = bodyAsChannel().readBuffer(limit + 1).readByteArray()
    if (bytes.size > limit) throw OversizedResponse()
    return bytes
}
