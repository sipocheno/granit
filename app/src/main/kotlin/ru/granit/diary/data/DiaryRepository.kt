package ru.granit.diary.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.contract.DiaryRemoteSource
import ru.granit.diary.core.model.contract.DiaryResult
import ru.granit.diary.core.model.contract.SessionCredentials
import ru.granit.diary.core.model.contract.SessionStorage
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.Student
import ru.granit.diary.core.model.entity.Teacher
import ru.granit.diary.core.storage.db.DiaryDatabase
import ru.granit.diary.core.storage.db.entity.GradeWeightOverrideEntity
import ru.granit.diary.core.storage.db.entity.HomeworkCheckEntity
import ru.granit.diary.core.storage.db.entity.LessonNoteEntity
import ru.granit.diary.core.storage.db.entity.PersonalHomeworkEntity
import ru.granit.diary.core.storage.db.entity.SyncMetaEntity
import ru.granit.diary.core.storage.db.mapper.toDomain
import ru.granit.diary.core.storage.db.mapper.toEntity

data class SyncStatus(
    val lastSuccessEpochMillis: Long? = null,
    val lastError: DiaryError? = null,
)

data class SubjectOption(
    val id: String,
    val name: String,
)

data class SyncGradesResult(
    val error: DiaryError?,
    val newGrades: List<Grade>,
)

interface DiaryRepository {
    val sessionFlow: Flow<SessionCredentials?>
    val selectedPeriodIdFlow: StateFlow<String?>

    fun setSelectedPeriodId(periodId: String?)

    fun observeStudents(): Flow<List<Student>>
    fun observeTeachers(studentId: String): Flow<List<Teacher>>
    fun observePeriods(studentId: String): Flow<List<Period>>
    fun observeLessonsForDate(studentId: String, date: LocalDate): Flow<List<Lesson>>
    fun observeLessonsInRange(studentId: String, from: LocalDate, to: LocalDate): Flow<List<Lesson>>
    fun observeGradesForPeriod(studentId: String, periodId: String): Flow<List<Grade>>
    fun observeGradesInRange(studentId: String, from: LocalDate, to: LocalDate): Flow<List<Grade>>
    fun observeGradesForSubject(studentId: String, subjectId: String, periodId: String?): Flow<List<Grade>>
    fun observeGradesForSubjectInRange(studentId: String, subjectId: String, from: LocalDate, to: LocalDate): Flow<List<Grade>>
    fun observeGradeWeightOverrides(): Flow<Map<String, Double>>
    fun observeLessonNotes(): Flow<Map<String, String>>
    fun observeFinalGrades(studentId: String, periodId: String): Flow<List<FinalGrade>>
    fun observeAllHomework(studentId: String): Flow<List<Homework>>
    fun observeSubjects(studentId: String): Flow<List<SubjectOption>>
    fun observeSyncStatus(): Flow<SyncStatus>

    suspend fun getSession(): SessionCredentials?
    suspend fun getLessonsForDate(studentId: String, date: LocalDate): List<Lesson>
    suspend fun saveSession(session: SessionCredentials)
    suspend fun selectStudent(studentId: String)
    suspend fun clearSessionAndCache()
    suspend fun clearCacheOnly()

    suspend fun syncStudents(): DiaryResult<List<Student>>
    suspend fun syncTeachers(studentId: String): DiaryResult<List<Teacher>>
    suspend fun syncPeriods(studentId: String): DiaryResult<List<Period>>
    suspend fun syncWeek(studentId: String, weekStart: LocalDate): DiaryError?
    suspend fun syncGrades(studentId: String, period: Period, detectNewGrades: Boolean = true): SyncGradesResult
    suspend fun syncHomework(studentId: String, from: LocalDate, to: LocalDate): DiaryError?
    suspend fun bootstrapStudent(studentId: String): DiaryError?

    suspend fun toggleHomeworkCompleted(homeworkId: String, isCompleted: Boolean)
    suspend fun setGradeWeightOverride(gradeId: String, weight: Double)
    suspend fun saveLessonNote(lessonId: String, text: String)
    suspend fun buildDiagnosticReport(studentId: String?): String
    suspend fun addPersonalHomework(studentId: String, subjectId: String, subjectName: String, date: LocalDate, text: String)
    suspend fun deletePersonalHomework(homeworkId: String)
}

/**
 * Offline-First координатор: UI и виджеты всегда читают данные только из Room Flow,
 * а сетевые запросы выполняются в фоне через SpbApiClient или FakeSpbRemoteSource.
 */
class DiaryRepositoryImpl(
    private val database: DiaryDatabase,
    private val sessionStorage: SessionStorage,
    private val realSource: DiaryRemoteSource,
    private val demoSource: DiaryRemoteSource,
) : DiaryRepository {

    override val sessionFlow: Flow<SessionCredentials?> = sessionStorage.sessionFlow

    private val _selectedPeriodId = MutableStateFlow<String?>(null)
    override val selectedPeriodIdFlow: StateFlow<String?> = _selectedPeriodId.asStateFlow()

    override fun setSelectedPeriodId(periodId: String?) {
        _selectedPeriodId.value = periodId
    }

    private suspend fun activeSource(): DiaryRemoteSource =
        if (sessionStorage.getSession()?.isDemoMode == true) demoSource else realSource

    override fun observeStudents(): Flow<List<Student>> =
        database.studentDao().observeStudents().map { list -> list.map { it.toDomain() } }

    override fun observeTeachers(studentId: String): Flow<List<Teacher>> =
        database.teacherDao().observeTeachers(studentId).map { list -> list.map { it.toDomain() } }

    override fun observePeriods(studentId: String): Flow<List<Period>> =
        database.periodDao().observePeriods(studentId).map { list -> list.map { it.toDomain() } }

    override fun observeLessonsForDate(studentId: String, date: LocalDate): Flow<List<Lesson>> {
        val epochDay = date.toEpochDay()
        return combine(
            database.lessonDao().observeLessonsForDate(studentId, epochDay),
            database.gradeDao().observeGradesInRange(studentId, epochDay, epochDay),
            database.homeworkDao().observeHomeworksInRange(studentId, epochDay, epochDay),
            database.homeworkDao().observeChecks(),
            observeGradeWeightOverrides(),
        ) { lessons, grades, homeworks, checks, weights ->
            val checkMap = checks.associate { it.homeworkId to it.isCompleted }
            val hwByLesson = homeworks.filter { it.lessonId != null }.associateBy { it.lessonId }
            val hwBySubject = homeworks.associateBy { it.subjectId }
            lessons.map { lesson ->
                val lessonGrades = grades
                    .filter { it.lessonId == lesson.id || (it.lessonId == null && it.subjectId == lesson.subjectId) }
                    .map { g -> g.toDomain().applyWeight(weights) }
                val matchedHw = hwByLesson[lesson.id] ?: hwBySubject[lesson.subjectId]
                lesson.toDomain(
                    grades = lessonGrades,
                    homework = matchedHw?.toDomain(isCompleted = checkMap[matchedHw.id] == true),
                )
            }
        }
    }

    override fun observeLessonsInRange(
        studentId: String,
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<Lesson>> {
        val fromDay = from.toEpochDay()
        val toDay = to.toEpochDay()
        return combine(
            database.lessonDao().observeLessonsInRange(studentId, fromDay, toDay),
            database.gradeDao().observeGradesInRange(studentId, fromDay, toDay),
            database.homeworkDao().observeHomeworksInRange(studentId, fromDay, toDay),
            database.homeworkDao().observeChecks(),
            observeGradeWeightOverrides(),
        ) { lessons, grades, homeworks, checks, weights ->
            val checkMap = checks.associate { it.homeworkId to it.isCompleted }
            val gradesByDaySubject = grades.groupBy { it.dateEpochDay to it.subjectId }
            val gradesByLesson = grades.filter { it.lessonId != null }.groupBy { it.lessonId }
            val hwByLesson = homeworks.filter { it.lessonId != null }.associateBy { it.lessonId }
            val hwByDaySubject = homeworks.associateBy { it.dateEpochDay to it.subjectId }

            lessons.map { lesson ->
                val lessonGrades = (gradesByLesson[lesson.id]
                    ?: gradesByDaySubject[lesson.dateEpochDay to lesson.subjectId].orEmpty())
                    .map { g -> g.toDomain().applyWeight(weights) }
                val matchedHw = hwByLesson[lesson.id]
                    ?: hwByDaySubject[lesson.dateEpochDay to lesson.subjectId]
                lesson.toDomain(
                    grades = lessonGrades,
                    homework = matchedHw?.toDomain(isCompleted = checkMap[matchedHw.id] == true),
                )
            }
        }
    }

    override fun observeGradeWeightOverrides(): Flow<Map<String, Double>> =
        database.gradeWeightDao().observeAll().map { list ->
            list.associate { it.gradeId to it.weight }
        }

    override fun observeLessonNotes(): Flow<Map<String, String>> =
        database.lessonNoteDao().observeAll().map { list ->
            list.associate { it.lessonId to it.text }
        }

    override fun observeGradesForPeriod(studentId: String, periodId: String): Flow<List<Grade>> =
        combine(
            database.gradeDao().observeGradesForPeriod(studentId, periodId),
            observeGradeWeightOverrides(),
        ) { list, weights ->
            list.map { it.toDomain().applyWeight(weights) }
        }

    override fun observeGradesInRange(studentId: String, from: LocalDate, to: LocalDate): Flow<List<Grade>> =
        combine(
            database.gradeDao().observeGradesInRange(studentId, from.toEpochDay(), to.toEpochDay()),
            observeGradeWeightOverrides(),
        ) { list, weights ->
            list.map { it.toDomain().applyWeight(weights) }
        }

    override fun observeGradesForSubject(
        studentId: String,
        subjectId: String,
        periodId: String?,
    ): Flow<List<Grade>> =
        combine(
            database.gradeDao().observeGradesForSubject(studentId, subjectId, periodId),
            observeGradeWeightOverrides(),
        ) { list, weights ->
            list.map { it.toDomain().applyWeight(weights) }
        }

    override fun observeGradesForSubjectInRange(
        studentId: String,
        subjectId: String,
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<Grade>> =
        combine(
            database.gradeDao().observeGradesInRange(studentId, from.toEpochDay(), to.toEpochDay()),
            observeGradeWeightOverrides(),
        ) { list, weights ->
            list.filter { it.subjectId == subjectId }.map { it.toDomain().applyWeight(weights) }
        }

    override fun observeFinalGrades(studentId: String, periodId: String): Flow<List<FinalGrade>> =
        database.gradeDao().observeFinalGrades(studentId, periodId)
            .map { list -> list.map { it.toDomain() } }

    override fun observeAllHomework(studentId: String): Flow<List<Homework>> =
        combine(
            database.homeworkDao().observeHomeworks(studentId),
            database.homeworkDao().observePersonalHomeworks(studentId),
            database.homeworkDao().observeChecks(),
        ) { portalList, personalList, checks ->
            val checkMap = checks.associate { it.homeworkId to it.isCompleted }
            val mappedPortal = portalList.map { it.toDomain(checkMap[it.id] == true) }
            val mappedPersonal = personalList.map { it.toDomain(checkMap[it.id] == true) }
            (mappedPortal + mappedPersonal)
                .sortedWith(compareBy<Homework> { it.date }.thenBy { it.subjectName })
        }

    override fun observeSubjects(studentId: String): Flow<List<SubjectOption>> =
        database.lessonDao().observeSubjects(studentId)
            .map { tuples -> tuples.map { SubjectOption(it.subjectId, it.subjectName) } }

    override fun observeSyncStatus(): Flow<SyncStatus> =
        database.syncMetaDao().observeMeta(GLOBAL_META_KEY).map { meta ->
            SyncStatus(
                lastSuccessEpochMillis = meta?.lastSuccessEpochMillis,
                lastError = meta?.lastErrorType?.let(::decodeError),
            )
        }

    override suspend fun getSession(): SessionCredentials? = sessionStorage.getSession()

    override suspend fun getLessonsForDate(studentId: String, date: LocalDate): List<Lesson> =
        observeLessonsForDate(studentId, date).firstOrNull().orEmpty()

    override suspend fun saveSession(session: SessionCredentials) {
        sessionStorage.saveSession(session)
    }

    override suspend fun selectStudent(studentId: String) {
        sessionStorage.updateSelectedStudent(studentId)
    }

    override suspend fun clearSessionAndCache() {
        lastBootstrappedStudentId = null
        lastBootstrapAtMillis = 0L
        database.clearCachedPortalData()
        sessionStorage.clearSession()
    }

    override suspend fun clearCacheOnly() {
        lastBootstrappedStudentId = null
        lastBootstrapAtMillis = 0L
        database.clearCachedPortalData()
    }

    override suspend fun syncStudents(): DiaryResult<List<Student>> {
        val result = activeSource().fetchStudents()
        when (result) {
            is DiaryResult.Success -> {
                if (result.data.isNotEmpty()) {
                    database.studentDao().deleteAll()
                    database.studentDao().upsertAll(result.data.map { it.toEntity() })
                }
                recordSyncSuccess()
            }
            is DiaryResult.Failure -> recordSyncError(result.error)
        }
        return result
    }

    override suspend fun syncTeachers(studentId: String): DiaryResult<List<Teacher>> {
        val result = activeSource().fetchTeachers(studentId)
        when (result) {
            is DiaryResult.Success -> {
                if (result.data.isNotEmpty()) {
                    database.teacherDao().replaceForStudent(
                        studentId = studentId,
                        items = result.data.map { it.toEntity(studentId) },
                    )
                }
                recordSyncSuccess()
            }
            is DiaryResult.Failure -> recordSyncError(result.error)
        }
        return result
    }

    override suspend fun syncPeriods(studentId: String): DiaryResult<List<Period>> {
        val result = activeSource().fetchPeriods(studentId)
        when (result) {
            is DiaryResult.Success -> {
                database.periodDao().replaceForStudent(
                    studentId = studentId,
                    items = result.data.map { it.toEntity(studentId) },
                )
                recordSyncSuccess()
            }
            is DiaryResult.Failure -> recordSyncError(result.error)
        }
        return result
    }

    override suspend fun syncWeek(studentId: String, weekStart: LocalDate): DiaryError? {
        val monday = weekStart.with(DayOfWeek.MONDAY)
        val sunday = monday.plusDays(6)
        val result = activeSource().fetchSchedule(studentId, monday, sunday)
        return when (result) {
            is DiaryResult.Success -> {
                val lessons = result.data
                database.lessonDao().replaceRange(
                    studentId = studentId,
                    fromEpochDay = monday.toEpochDay(),
                    toEpochDay = sunday.toEpochDay(),
                    items = lessons.map { it.toEntity(studentId) },
                )
                val nestedHomework = lessons.mapNotNull { it.homework }
                if (nestedHomework.isNotEmpty()) {
                    database.homeworkDao().insertHomeworks(
                        nestedHomework.map { it.toEntity(studentId) },
                    )
                }
                recordSyncSuccess()
                null
            }
            is DiaryResult.Failure -> {
                recordSyncError(result.error)
                result.error
            }
        }
    }

    override suspend fun syncGrades(
        studentId: String,
        period: Period,
        detectNewGrades: Boolean,
    ): SyncGradesResult {
        val source = activeSource()
        val previousIds = if (detectNewGrades) {
            database.gradeDao().getGradeIdsForPeriod(studentId, period.id).toSet()
        } else {
            emptySet()
        }

        val result = source.fetchGrades(studentId, period.id, period.startDate, period.endDate)
        return when (result) {
            is DiaryResult.Success -> {
                val incoming = result.data
                val newItems = if (detectNewGrades && previousIds.isNotEmpty()) {
                    incoming.filter { it.id !in previousIds && it.isNumeric }
                } else {
                    emptyList()
                }
                database.gradeDao().deleteInRange(
                    studentId = studentId,
                    fromEpochDay = period.startDate.toEpochDay(),
                    toEpochDay = period.endDate.toEpochDay(),
                )
                database.gradeDao().insertAll(
                    items = incoming.map { it.toEntity(studentId, fallbackPeriodId = period.id) },
                )
                val finalsResult = source.fetchFinalGrades(studentId, period.id)
                if (finalsResult is DiaryResult.Success) {
                    database.gradeDao().replaceFinalForPeriod(
                        studentId = studentId,
                        periodId = period.id,
                        items = finalsResult.data.map { it.toEntity(studentId) },
                    )
                }
                recordSyncSuccess()
                SyncGradesResult(error = null, newGrades = newItems)
            }
            is DiaryResult.Failure -> {
                recordSyncError(result.error)
                SyncGradesResult(error = result.error, newGrades = emptyList())
            }
        }
    }

    override suspend fun syncHomework(studentId: String, from: LocalDate, to: LocalDate): DiaryError? {
        val result = activeSource().fetchHomework(studentId, from, to)
        return when (result) {
            is DiaryResult.Success -> {
                database.homeworkDao().replaceHomeworksInRange(
                    studentId = studentId,
                    fromEpochDay = from.toEpochDay(),
                    toEpochDay = to.toEpochDay(),
                    items = result.data.map { it.toEntity(studentId) },
                )
                recordSyncSuccess()
                null
            }
            is DiaryResult.Failure -> {
                recordSyncError(result.error)
                result.error
            }
        }
    }

    @Volatile
    private var lastBootstrappedStudentId: String? = null
    private var lastBootstrapAtMillis: Long = 0L

    override suspend fun bootstrapStudent(studentId: String): DiaryError? {
        val now = System.currentTimeMillis()
        if (lastBootstrappedStudentId == studentId && now - lastBootstrapAtMillis < 120_000L) {
            return null
        }
        lastBootstrappedStudentId = studentId
        lastBootstrapAtMillis = now
        val periodsResult = syncPeriods(studentId)
        val periods = periodsResult.getOrNull().orEmpty()
        val periodsError = periodsResult.errorOrNull()

        val monday = DateFormatting.mondayOf(LocalDate.now())
        val weekError = syncWeek(studentId, monday)
        syncWeek(studentId, monday.plusWeeks(1))
        syncWeek(studentId, monday.minusWeeks(1))

        val currentPeriod = periods.firstOrNull { it.isCurrent } ?: periods.firstOrNull()
        val yearPeriod = periods.firstOrNull { it.type == ru.granit.diary.core.model.entity.PeriodType.YEAR }
        val gradesError = (yearPeriod ?: currentPeriod)?.let {
            syncGrades(studentId, it, detectNewGrades = false).error
        }
        if (currentPeriod != null && currentPeriod.id != yearPeriod?.id) {
            val finals = activeSource().fetchFinalGrades(studentId, currentPeriod.id)
            if (finals is DiaryResult.Success && finals.data.isNotEmpty()) {
                database.gradeDao().replaceFinalForPeriod(
                    studentId = studentId,
                    periodId = currentPeriod.id,
                    items = finals.data.map { it.toEntity(studentId) },
                )
            }
        }
        val hwError = syncHomework(studentId, monday.minusDays(14), monday.plusDays(21))
        syncTeachers(studentId)
        return weekError ?: gradesError ?: hwError ?: periodsError
    }

    override suspend fun toggleHomeworkCompleted(homeworkId: String, isCompleted: Boolean) {
        database.homeworkDao().upsertCheck(
            HomeworkCheckEntity(
                homeworkId = homeworkId,
                isCompleted = isCompleted,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    override suspend fun setGradeWeightOverride(gradeId: String, weight: Double) {
        val safeWeight = weight.coerceIn(0.5, 5.0)
        if (kotlin.math.abs(safeWeight - 1.0) < 0.001) {
            database.gradeWeightDao().delete(gradeId)
        } else {
            database.gradeWeightDao().upsert(
                GradeWeightOverrideEntity(
                    gradeId = gradeId,
                    weight = safeWeight,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                ),
            )
        }
    }

    override suspend fun saveLessonNote(lessonId: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            database.lessonNoteDao().delete(lessonId)
        } else {
            database.lessonNoteDao().upsert(
                LessonNoteEntity(
                    lessonId = lessonId,
                    text = trimmed,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                ),
            )
        }
    }

    override suspend fun buildDiagnosticReport(studentId: String?): String {
        val meta = database.syncMetaDao().getMeta(GLOBAL_META_KEY)
        val overrides = database.gradeWeightDao().observeAll().firstOrNull()?.size ?: 0
        val notes = database.lessonNoteDao().observeAll().firstOrNull()?.size ?: 0
        val periodsCount = studentId?.let { database.periodDao().getPeriods(it).size } ?: 0
        val teachersCount = studentId?.let { database.teacherDao().observeTeachers(it).firstOrNull()?.size } ?: 0
        val gradesCount = studentId?.let { database.gradeDao().observeAllGrades(it).firstOrNull()?.size } ?: 0
        val hwCount = studentId?.let { database.homeworkDao().observeHomeworks(it).firstOrNull()?.size } ?: 0
        val lastOk = meta?.lastSuccessEpochMillis?.let { DateFormatting.formatEpochMillisTime(it) } ?: "—"
        return buildString {
            appendLine("Гранит — диагностический отчёт")
            appendLine("Версия БД: 4")
            appendLine("Периоды: $periodsCount")
            appendLine("Оценки: $gradesCount")
            appendLine("ДЗ: $hwCount")
            appendLine("Учителя: $teachersCount")
            appendLine("Пользовательские коэффициенты: $overrides")
            appendLine("Заметки к урокам: $notes")
            appendLine("Последняя синхронизация: $lastOk")
            appendLine("Последняя ошибка: ${meta?.lastErrorType ?: "нет"}")
        }
    }

    private fun Grade.applyWeight(overrides: Map<String, Double>): Grade {
        val custom = overrides[id] ?: return this
        return copy(weight = custom)
    }

    override suspend fun addPersonalHomework(
        studentId: String,
        subjectId: String,
        subjectName: String,
        date: LocalDate,
        text: String,
    ) {
        val id = "personal-${UUID.randomUUID()}"
        database.homeworkDao().upsertPersonalHomework(
            PersonalHomeworkEntity(
                id = id,
                studentId = studentId,
                subjectId = subjectId,
                subjectName = subjectName,
                dateEpochDay = date.toEpochDay(),
                text = text.trim(),
                createdAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    override suspend fun deletePersonalHomework(homeworkId: String) {
        database.homeworkDao().deletePersonalHomework(homeworkId)
    }

    private suspend fun recordSyncSuccess() {
        val now = System.currentTimeMillis()
        database.syncMetaDao().upsert(
            SyncMetaEntity(
                key = GLOBAL_META_KEY,
                lastSuccessEpochMillis = now,
                lastAttemptEpochMillis = now,
                lastErrorType = null,
            ),
        )
    }

    private suspend fun recordSyncError(error: DiaryError) {
        val existing = database.syncMetaDao().getMeta(GLOBAL_META_KEY)
        database.syncMetaDao().upsert(
            SyncMetaEntity(
                key = GLOBAL_META_KEY,
                lastSuccessEpochMillis = existing?.lastSuccessEpochMillis,
                lastAttemptEpochMillis = System.currentTimeMillis(),
                lastErrorType = encodeError(error),
            ),
        )
    }

    private fun encodeError(error: DiaryError): String = when (error) {
        DiaryError.SessionExpired -> "SESSION_EXPIRED"
        DiaryError.NetworkUnavailable -> "NETWORK_UNAVAILABLE"
        DiaryError.PortalMaintenance -> "PORTAL_MAINTENANCE"
        is DiaryError.ParseError -> "PARSE_ERROR"
        is DiaryError.Unknown -> "UNKNOWN"
    }

    private fun decodeError(code: String): DiaryError? = when (code) {
        "SESSION_EXPIRED" -> DiaryError.SessionExpired
        "NETWORK_UNAVAILABLE" -> DiaryError.NetworkUnavailable
        "PORTAL_MAINTENANCE" -> DiaryError.PortalMaintenance
        "PARSE_ERROR" -> DiaryError.ParseError()
        "UNKNOWN" -> DiaryError.Unknown()
        else -> null
    }

    private companion object {
        const val GLOBAL_META_KEY = "global"
    }
}
