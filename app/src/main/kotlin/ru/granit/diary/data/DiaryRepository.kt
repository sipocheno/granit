package ru.granit.diary.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.granit.diary.core.model.calculator.WorkTypeWeights
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.contract.DiaryRemoteSource
import ru.granit.diary.core.model.contract.DiaryResult
import ru.granit.diary.core.model.contract.DownloadedFile
import ru.granit.diary.core.model.contract.PortalDescriptor
import ru.granit.diary.core.model.contract.PortalRegistry
import ru.granit.diary.core.model.contract.SessionCredentials
import ru.granit.diary.core.model.contract.SessionStorage
import ru.granit.diary.core.model.entity.BellPresets
import ru.granit.diary.core.model.entity.BellProfile
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.PeriodType
import ru.granit.diary.core.model.entity.Student
import ru.granit.diary.core.model.entity.Teacher
import ru.granit.diary.core.storage.db.DiaryDatabase
import ru.granit.diary.core.storage.db.UserDatabase
import ru.granit.diary.core.storage.db.entity.BellProfileDateEntity
import ru.granit.diary.core.storage.db.entity.GradeWeightOverrideEntity
import ru.granit.diary.core.storage.db.entity.HomeworkCheckEntity
import ru.granit.diary.core.storage.db.entity.LessonNoteEntity
import ru.granit.diary.core.storage.db.entity.PersonalAttachmentEntity
import ru.granit.diary.core.storage.db.entity.PersonalHomeworkEntity
import ru.granit.diary.core.storage.db.entity.ScheduleChangeEntity
import ru.granit.diary.core.storage.db.entity.SyncMetaEntity
import ru.granit.diary.core.storage.db.mapper.toDomain
import ru.granit.diary.core.storage.db.mapper.toEntity
import ru.granit.diary.core.storage.prefs.UserPreferencesStore

data class SyncStatus(
    val lastSuccessEpochMillis: Long? = null,
    val lastError: DiaryError? = null,
)

data class SubjectOption(
    val id: String,
    val name: String,
)

enum class SearchHitKind(val label: String) {
    TOPIC("Тема урока"),
    HOMEWORK("ДЗ"),
    NOTE("Заметка"),
    COMMENT("Комментарий"),
}

data class DiarySearchHit(
    val id: String,
    val kind: SearchHitKind,
    val subjectId: String?,
    val subjectName: String,
    val date: LocalDate?,
    val lessonId: String? = null,
    val snippet: String,
)

data class ScheduleChange(
    val date: LocalDate,
    val lessonNumber: Int,
    val subjectId: String,
    val subjectName: String,
    val description: String,
)

data class SyncWeekResult(
    val error: DiaryError?,
    val changes: List<ScheduleChange> = emptyList(),
    val skippedAsFresh: Boolean = false,
)

data class SyncGradesResult(
    val error: DiaryError?,
    val newGrades: List<Grade>,
    val newRemarks: List<Grade> = emptyList(),
    val skippedAsFresh: Boolean = false,
)

data class SyncHomeworkResult(
    val error: DiaryError?,
    val newHomeworks: List<Homework> = emptyList(),
    val skippedAsFresh: Boolean = false,
)

@Serializable
data class GranitBackupPayload(
    val version: Int = 1,
    val exportedAtEpochMillis: Long = System.currentTimeMillis(),
    val homeworkChecks: List<BackupCheckItem> = emptyList(),
    val personalHomeworks: List<BackupPersonalHwItem> = emptyList(),
    val lessonNotes: List<BackupLessonNoteItem> = emptyList(),
    val gradeWeightOverrides: List<BackupWeightItem> = emptyList(),
    val workTypeWeights: Map<String, Double> = emptyMap(),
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
)

@Serializable
data class BackupLessonNoteItem(
    val lessonId: String,
    val text: String,
    val updatedAt: Long,
    val reminderAt: Long? = null,
)

@Serializable
data class BackupWeightItem(val gradeId: String, val weight: Double, val updatedAt: Long)

private val backupJson = Json {
    ignoreUnknownKeys = true
    prettyPrint = true
    encodeDefaults = true
}

interface DiaryRepository {
    val sessionFlow: Flow<SessionCredentials?>
    val selectedPeriodIdFlow: StateFlow<String?>

    fun setSelectedPeriodId(periodId: String?)

    fun observeStudents(): Flow<List<Student>>
    fun observeTeachers(studentId: String): Flow<List<Teacher>>
    fun observePeriods(studentId: String): Flow<List<Period>>
    fun observeAcademicPeriods(studentId: String): Flow<List<Period>>
    fun observeVacations(studentId: String): Flow<List<Period>>
    fun observeLessonsForDate(studentId: String, date: LocalDate): Flow<List<Lesson>>
    fun observeLessonsInRange(studentId: String, from: LocalDate, to: LocalDate): Flow<List<Lesson>>
    fun observeGradesForPeriod(studentId: String, periodId: String): Flow<List<Grade>>
    fun observeGradesInRange(studentId: String, from: LocalDate, to: LocalDate): Flow<List<Grade>>
    fun observeGradesForSubject(studentId: String, subjectId: String, periodId: String?): Flow<List<Grade>>
    fun observeGradesForSubjectInRange(studentId: String, subjectId: String, from: LocalDate, to: LocalDate): Flow<List<Grade>>
    fun observeDistinctWorkTypes(studentId: String): Flow<List<String>>
    fun observeGradeWeightOverrides(): Flow<Map<String, Double>>
    fun observeLessonNotes(): Flow<Map<String, String>>
    fun observeLessonNoteEntities(): Flow<Map<String, LessonNoteEntity>>
    fun observePersonalAttachments(ownerKind: String, ownerId: String): Flow<List<PersonalAttachmentEntity>>
    fun observeAllPersonalAttachments(): Flow<List<PersonalAttachmentEntity>>
    fun observeScheduleChanges(studentId: String): Flow<List<ScheduleChangeEntity>>
    fun observeUnreadChangesCount(studentId: String): Flow<Int>
    fun observeBellProfileDates(): Flow<Map<Long, String>>
    fun observeFinalGrades(studentId: String, periodId: String): Flow<List<FinalGrade>>
    fun observeAllHomework(studentId: String): Flow<List<Homework>>
    fun observeSubjects(studentId: String): Flow<List<SubjectOption>>
    fun observeSyncStatus(): Flow<SyncStatus>

    suspend fun getSession(): SessionCredentials?
    suspend fun activePortalDescriptor(): PortalDescriptor
    suspend fun downloadAttachment(url: String, fallbackName: String): DiaryResult<DownloadedFile>
    suspend fun getLessonsForDate(studentId: String, date: LocalDate): List<Lesson>
    suspend fun getLessonsInRange(studentId: String, from: LocalDate, to: LocalDate): List<Lesson>
    suspend fun getHomeworksForDate(studentId: String, date: LocalDate): List<Homework>
    suspend fun getNotesWithReminders(): List<LessonNoteEntity>
    suspend fun saveSession(session: SessionCredentials)
    suspend fun selectStudent(studentId: String)
    suspend fun clearSessionAndCache()
    suspend fun clearCacheOnly()

    suspend fun syncStudents(): DiaryResult<List<Student>>
    suspend fun syncTeachers(studentId: String, force: Boolean = false): DiaryResult<List<Teacher>>
    suspend fun syncPeriods(studentId: String, force: Boolean = false): DiaryResult<List<Period>>
    suspend fun syncWeek(studentId: String, weekStart: LocalDate, force: Boolean = false, detectChanges: Boolean = false): SyncWeekResult
    suspend fun syncGrades(studentId: String, period: Period, detectNewGrades: Boolean = true, force: Boolean = false): SyncGradesResult
    suspend fun syncHomework(studentId: String, from: LocalDate, to: LocalDate, force: Boolean = false, detectNew: Boolean = false): SyncHomeworkResult
    suspend fun bootstrapStudent(studentId: String, force: Boolean = false): DiaryError?
    suspend fun markScheduleChangesRead(studentId: String)

    suspend fun toggleHomeworkCompleted(homeworkId: String, isCompleted: Boolean)
    suspend fun setGradeWeightOverride(gradeId: String, weight: Double)
    suspend fun saveLessonNote(lessonId: String, text: String, reminderAtEpochMillis: Long? = null)
    suspend fun addPersonalAttachment(ownerKind: String, ownerId: String, localPath: String, displayName: String)
    suspend fun deletePersonalAttachment(id: String)
    suspend fun setBellProfileForDate(date: LocalDate, profileId: String?)
    suspend fun movePersonalHomeworkToDate(homeworkId: String, newDate: LocalDate)
    suspend fun buildDiagnosticReport(studentId: String?): String
    suspend fun exportBackupJson(studentId: String): String
    suspend fun importBackupJson(studentId: String, rawJson: String): Result<Int>
    suspend fun searchLocal(studentId: String, query: String): List<DiarySearchHit>
    suspend fun addPersonalHomework(
        studentId: String,
        subjectId: String,
        subjectName: String,
        date: LocalDate,
        text: String,
        existingId: String? = null,
    )
    suspend fun deletePersonalHomework(homeworkId: String)
}

/**
 * Offline-First координатор:
 * - UI и виджеты читают данные только из Room Flow (`DiaryDatabase` + `UserDatabase`).
 * - Сетевые запросы делегируются активному `PortalProvider` из `PortalRegistry`
 *   (никакого хардкода конкретного регионального портала).
 */
class DiaryRepositoryImpl(
    private val database: DiaryDatabase,
    private val userDatabase: UserDatabase,
    private val sessionStorage: SessionStorage,
    private val preferencesStore: UserPreferencesStore,
    private val portalRegistry: PortalRegistry,
) : DiaryRepository {

    override val sessionFlow: Flow<SessionCredentials?> = sessionStorage.sessionFlow

    private val _selectedPeriodId = MutableStateFlow<String?>(null)
    override val selectedPeriodIdFlow: StateFlow<String?> = _selectedPeriodId.asStateFlow()

    override fun setSelectedPeriodId(periodId: String?) {
        _selectedPeriodId.value = periodId
    }

    private suspend fun activeProvider() =
        portalRegistry.getOrDefault(sessionStorage.getSession()?.resolvedProviderId)

    private suspend fun activeSource(): DiaryRemoteSource = activeProvider().remoteSource

    override suspend fun activePortalDescriptor(): PortalDescriptor = activeProvider().descriptor

    override suspend fun downloadAttachment(url: String, fallbackName: String): DiaryResult<DownloadedFile> {
        val downloader = activeProvider().attachmentDownloader
            ?: return DiaryResult.Failure(DiaryError.Unknown("Скачивание вложений недоступно для этого портала"))
        return downloader.download(url, fallbackName)
    }

    override fun observeStudents(): Flow<List<Student>> =
        combine(
            database.studentDao().observeStudents(),
            sessionStorage.sessionFlow,
        ) { list, session ->
            val activeProviderId = session?.resolvedProviderId
            val filtered = if (activeProviderId != null) {
                list.filter { it.providerId == activeProviderId }
            } else {
                list
            }
            filtered.map { it.toDomain() }
        }

    override fun observeTeachers(studentId: String): Flow<List<Teacher>> =
        database.teacherDao().observeTeachers(studentId).map { list -> list.map { it.toDomain() } }

    override fun observePeriods(studentId: String): Flow<List<Period>> =
        database.periodDao().observePeriods(studentId).map { list -> list.map { it.toDomain() } }

    override fun observeAcademicPeriods(studentId: String): Flow<List<Period>> =
        observePeriods(studentId).map { list -> list.filter { it.type != PeriodType.VACATION } }

    override fun observeVacations(studentId: String): Flow<List<Period>> =
        observePeriods(studentId).map { list ->
            list.filter { it.type == PeriodType.VACATION }.sortedBy { it.startDate }
        }

    override fun observeBellProfileDates(): Flow<Map<Long, String>> =
        userDatabase.bellProfileDateDao().observeAll().map { list ->
            list.associate { it.dateEpochDay to it.profileId }
        }

    private fun observeLessonPrefsSlice() =
        preferencesStore.preferencesFlow
            .map { prefs ->
                LessonPrefsSlice(
                    workTypeWeights = prefs.workTypeWeights,
                    customBellsEnabled = prefs.customBellsEnabled,
                    customBells = prefs.customBells,
                    bellProfiles = prefs.bellProfiles,
                    saturdayProfileId = prefs.saturdayProfileId,
                )
            }
            .distinctUntilChanged()

    override fun observeLessonsForDate(studentId: String, date: LocalDate): Flow<List<Lesson>> {
        val epochDay = date.toEpochDay()
        val settingsTriple = combine(
            observeGradeWeightOverrides(),
            observeLessonPrefsSlice(),
            observeBellProfileDates(),
        ) { w, p, bd -> Triple(w, p, bd) }

        return combine(
            database.lessonDao().observeLessonsForDate(studentId, epochDay),
            database.gradeDao().observeGradesInRange(studentId, epochDay, epochDay),
            database.homeworkDao().observeHomeworksInRange(studentId, epochDay, epochDay),
            userDatabase.userHomeworkDao().observeChecks(),
            settingsTriple,
        ) { lessons, grades, homeworks, checks, (overrides, prefs, bellDates) ->
            val checkMap = checks.associate { it.homeworkId to it.isCompleted }
            val hwByLesson = homeworks.filter { it.lessonId != null }.associateBy { it.lessonId }
            val hwBySubject = homeworks.associateBy { it.subjectId }
            val mapped = lessons.map { lesson ->
                val lessonGrades = grades
                    .filter { it.lessonId == lesson.id || (it.lessonId == null && it.subjectId == lesson.subjectId) }
                    .map { g -> g.toDomain().applyWeights(overrides, prefs.workTypeWeights) }
                val matchedHw = hwByLesson[lesson.id] ?: hwBySubject[lesson.subjectId]
                lesson.toDomain(
                    grades = lessonGrades,
                    homework = matchedHw?.toDomain(isCompleted = checkMap[matchedHw.id] == true),
                )
            }
            applyBellTiming(mapped, prefs.customBellsEnabled, prefs.customBells, prefs.bellProfiles, bellDates, prefs.saturdayProfileId)
        }.flowOn(Dispatchers.Default)
    }

    override fun observeLessonsInRange(
        studentId: String,
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<Lesson>> {
        val fromDay = from.toEpochDay()
        val toDay = to.toEpochDay()
        val settingsTriple = combine(
            observeGradeWeightOverrides(),
            observeLessonPrefsSlice(),
            observeBellProfileDates(),
        ) { w, p, bd -> Triple(w, p, bd) }

        return combine(
            database.lessonDao().observeLessonsInRange(studentId, fromDay, toDay),
            database.gradeDao().observeGradesInRange(studentId, fromDay, toDay),
            database.homeworkDao().observeHomeworksInRange(studentId, fromDay, toDay),
            userDatabase.userHomeworkDao().observeChecks(),
            settingsTriple,
        ) { lessons, grades, homeworks, checks, (overrides, prefs, bellDates) ->
            val checkMap = checks.associate { it.homeworkId to it.isCompleted }
            val gradesByDaySubject = grades.groupBy { it.dateEpochDay to it.subjectId }
            val gradesByLesson = grades.filter { it.lessonId != null }.groupBy { it.lessonId }
            val hwByLesson = homeworks.filter { it.lessonId != null }.associateBy { it.lessonId }
            val hwByDaySubject = homeworks.associateBy { it.dateEpochDay to it.subjectId }

            val mapped = lessons.map { lesson ->
                val lessonGrades = (gradesByLesson[lesson.id]
                    ?: gradesByDaySubject[lesson.dateEpochDay to lesson.subjectId].orEmpty())
                    .map { g -> g.toDomain().applyWeights(overrides, prefs.workTypeWeights) }
                val matchedHw = hwByLesson[lesson.id]
                    ?: hwByDaySubject[lesson.dateEpochDay to lesson.subjectId]
                lesson.toDomain(
                    grades = lessonGrades,
                    homework = matchedHw?.toDomain(isCompleted = checkMap[matchedHw.id] == true),
                )
            }
            applyBellTiming(mapped, prefs.customBellsEnabled, prefs.customBells, prefs.bellProfiles, bellDates, prefs.saturdayProfileId)
        }.flowOn(Dispatchers.Default)
    }

    private fun applyBellTiming(
        lessons: List<Lesson>,
        customBellsEnabled: Boolean,
        customBells: List<ru.granit.diary.core.model.entity.BellSlot>,
        bellProfiles: List<BellProfile>,
        bellDates: Map<Long, String>,
        saturdayProfileId: String?,
    ): List<Lesson> {
        if (lessons.isEmpty()) return lessons
        val grouped = lessons.groupBy { it.date }
        return grouped.entries.sortedBy { it.key }.flatMap { (date, dayLessons) ->
            val dateOverride = bellDates[date.toEpochDay()]
            val useProfile = dateOverride != null || (date.dayOfWeek == DayOfWeek.SATURDAY && saturdayProfileId != null)
            if (useProfile) {
                val profile = BellProfile.resolveForDate(date, bellProfiles, bellDates, saturdayProfileId)
                BellProfile.applyProfile(dayLessons, profile)
            } else {
                BellPresets.applyToLessons(dayLessons, customBellsEnabled, customBells)
            }
        }
    }

    override fun observeDistinctWorkTypes(studentId: String): Flow<List<String>> =
        database.gradeDao().observeDistinctWorkTypes(studentId)

    override fun observeGradeWeightOverrides(): Flow<Map<String, Double>> =
        userDatabase.gradeWeightDao().observeAll().map { list ->
            list.associate { it.gradeId to it.weight }
        }

    override fun observeLessonNotes(): Flow<Map<String, String>> =
        userDatabase.lessonNoteDao().observeAll().map { list ->
            list.associate { it.lessonId to it.text }
        }

    override fun observeLessonNoteEntities(): Flow<Map<String, LessonNoteEntity>> =
        userDatabase.lessonNoteDao().observeAll().map { list ->
            list.associateBy { it.lessonId }
        }

    override fun observePersonalAttachments(ownerKind: String, ownerId: String): Flow<List<PersonalAttachmentEntity>> =
        userDatabase.personalAttachmentDao().observeForOwner(ownerKind, ownerId)

    override fun observeAllPersonalAttachments(): Flow<List<PersonalAttachmentEntity>> =
        userDatabase.personalAttachmentDao().observeAll()

    override fun observeScheduleChanges(studentId: String): Flow<List<ScheduleChangeEntity>> =
        userDatabase.scheduleChangeDao().observeChanges(studentId)

    override fun observeUnreadChangesCount(studentId: String): Flow<Int> =
        userDatabase.scheduleChangeDao().observeUnreadCount(studentId)

    private fun observeWorkTypeWeights(): Flow<Map<String, Double>> =
        preferencesStore.preferencesFlow.map { it.workTypeWeights }.distinctUntilChanged()

    override fun observeGradesForPeriod(studentId: String, periodId: String): Flow<List<Grade>> =
        combine(
            database.gradeDao().observeGradesForPeriod(studentId, periodId),
            observeGradeWeightOverrides(),
            observeWorkTypeWeights(),
        ) { list, overrides, typeWeights ->
            list.map { it.toDomain().applyWeights(overrides, typeWeights) }
        }.flowOn(Dispatchers.Default)

    override fun observeGradesInRange(studentId: String, from: LocalDate, to: LocalDate): Flow<List<Grade>> =
        combine(
            database.gradeDao().observeGradesInRange(studentId, from.toEpochDay(), to.toEpochDay()),
            observeGradeWeightOverrides(),
            observeWorkTypeWeights(),
        ) { list, overrides, typeWeights ->
            list.map { it.toDomain().applyWeights(overrides, typeWeights) }
        }.flowOn(Dispatchers.Default)

    override fun observeGradesForSubject(
        studentId: String,
        subjectId: String,
        periodId: String?,
    ): Flow<List<Grade>> =
        combine(
            database.gradeDao().observeGradesForSubject(studentId, subjectId, periodId),
            observeGradeWeightOverrides(),
            observeWorkTypeWeights(),
        ) { list, overrides, typeWeights ->
            list.map { it.toDomain().applyWeights(overrides, typeWeights) }
        }.flowOn(Dispatchers.Default)

    override fun observeGradesForSubjectInRange(
        studentId: String,
        subjectId: String,
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<Grade>> =
        combine(
            database.gradeDao().observeGradesInRange(studentId, from.toEpochDay(), to.toEpochDay()),
            observeGradeWeightOverrides(),
            observeWorkTypeWeights(),
        ) { list, overrides, typeWeights ->
            list.filter { it.subjectId == subjectId }.map { it.toDomain().applyWeights(overrides, typeWeights) }
        }.flowOn(Dispatchers.Default)

    override fun observeFinalGrades(studentId: String, periodId: String): Flow<List<FinalGrade>> =
        database.gradeDao().observeFinalGrades(studentId, periodId)
            .map { list -> list.map { it.toDomain() } }

    override fun observeAllHomework(studentId: String): Flow<List<Homework>> =
        combine(
            database.homeworkDao().observeHomeworks(studentId),
            userDatabase.userHomeworkDao().observePersonalHomeworks(studentId),
            userDatabase.userHomeworkDao().observeChecks(),
        ) { portalList, personalList, checks ->
            val checkMap = checks.associate { it.homeworkId to it.isCompleted }
            val mappedPortal = portalList.map { it.toDomain(checkMap[it.id] == true) }
            val mappedPersonal = personalList.map { it.toDomain(checkMap[it.id] == true) }
            (mappedPortal + mappedPersonal)
                .sortedWith(compareBy<Homework> { it.date }.thenBy { it.subjectName })
        }.flowOn(Dispatchers.Default)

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

    override suspend fun getLessonsInRange(studentId: String, from: LocalDate, to: LocalDate): List<Lesson> =
        observeLessonsInRange(studentId, from, to).firstOrNull().orEmpty()

    override suspend fun getHomeworksForDate(studentId: String, date: LocalDate): List<Homework> {
        val day = date.toEpochDay()
        val portal = database.homeworkDao().getHomeworksSnapshot(studentId, day, day)
        val personal = userDatabase.userHomeworkDao().getAllPersonalHomeworks(studentId).filter { it.dateEpochDay == day }
        val checks = userDatabase.userHomeworkDao().getAllChecks().associate { it.homeworkId to it.isCompleted }
        val combined = portal.map { it.toDomain(checks[it.id] == true) } +
            personal.map { it.toDomain(checks[it.id] == true) }
        return combined.filter { it.isMeaningful }.sortedBy { it.subjectName }
    }

    override suspend fun getNotesWithReminders(): List<LessonNoteEntity> =
        userDatabase.lessonNoteDao().getNotesWithReminders()

    override suspend fun saveSession(session: SessionCredentials) {
        sessionStorage.saveSession(session)
    }

    override suspend fun selectStudent(studentId: String) {
        _selectedPeriodId.value = null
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
        val provider = activeProvider()
        val result = provider.remoteSource.fetchStudents()
        when (result) {
            is DiaryResult.Success -> {
                if (result.data.isNotEmpty()) {
                    database.studentDao().deleteByProvider(provider.descriptor.id)
                    database.studentDao().upsertAll(result.data.map { it.toEntity() })
                }
                recordSyncSuccess()
            }
            is DiaryResult.Failure -> recordSyncError(result.error)
        }
        return result
    }

    override suspend fun syncTeachers(studentId: String, force: Boolean): DiaryResult<List<Teacher>> {
        val provider = activeProvider()
        if (!provider.descriptor.capabilities.supportsTeachers) return DiaryResult.Success(emptyList())
        val key = "teachers:$studentId"
        if (!force && isFresh(key, TTL_TEACHERS_MS)) {
            val cached = database.teacherDao().observeTeachers(studentId).firstOrNull().orEmpty()
            if (cached.isNotEmpty()) return DiaryResult.Success(cached.map { it.toDomain() })
        }
        val result = provider.remoteSource.fetchTeachers(studentId)
        when (result) {
            is DiaryResult.Success -> {
                if (result.data.isNotEmpty()) {
                    database.teacherDao().replaceForStudent(
                        studentId = studentId,
                        items = result.data.map { it.toEntity(studentId) },
                    )
                }
                recordSyncSuccess(key)
            }
            is DiaryResult.Failure -> recordSyncError(result.error, key)
        }
        return result
    }

    override suspend fun syncPeriods(studentId: String, force: Boolean): DiaryResult<List<Period>> {
        val key = "periods:$studentId"
        if (!force && isFresh(key, TTL_PERIODS_MS)) {
            val cached = database.periodDao().getPeriods(studentId)
            if (cached.isNotEmpty()) return DiaryResult.Success(cached.map { it.toDomain() })
        }
        val result = activeSource().fetchPeriods(studentId)
        when (result) {
            is DiaryResult.Success -> {
                database.periodDao().replaceForStudent(
                    studentId = studentId,
                    items = result.data.map { it.toEntity(studentId) },
                )
                recordSyncSuccess(key)
            }
            is DiaryResult.Failure -> recordSyncError(result.error, key)
        }
        return result
    }

    override suspend fun syncWeek(
        studentId: String,
        weekStart: LocalDate,
        force: Boolean,
        detectChanges: Boolean,
    ): SyncWeekResult {
        val monday = weekStart.with(DayOfWeek.MONDAY)
        val sunday = monday.plusDays(6)
        val key = "week:$studentId:$monday"
        if (!force && isFresh(key, TTL_WEEK_MS)) {
            val hasData = database.lessonDao().getLessonsInRange(studentId, monday.toEpochDay(), sunday.toEpochDay()).isNotEmpty()
            if (hasData) return SyncWeekResult(error = null, skippedAsFresh = true)
        }

        val previousLessons = if (detectChanges) {
            database.lessonDao().getLessonsInRange(studentId, monday.toEpochDay(), sunday.toEpochDay())
                .map { it.toDomain() }
        } else {
            emptyList()
        }

        val result = activeSource().fetchSchedule(studentId, monday, sunday)
        return when (result) {
            is DiaryResult.Success -> {
                val lessons = result.data
                val changes = if (detectChanges && previousLessons.isNotEmpty()) {
                    detectScheduleChanges(previousLessons, lessons)
                } else {
                    emptyList()
                }
                if (changes.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    val providerId = activeProvider().descriptor.id
                    userDatabase.scheduleChangeDao().insertAll(
                        changes.map { ch ->
                            ScheduleChangeEntity(
                                id = "${providerId}_${studentId}_${ch.date.toEpochDay()}_${ch.lessonNumber}_${ch.description.hashCode()}",
                                studentId = studentId,
                                dateEpochDay = ch.date.toEpochDay(),
                                lessonNumber = ch.lessonNumber,
                                subjectId = ch.subjectId,
                                subjectName = ch.subjectName,
                                description = ch.description,
                                detectedAtEpochMillis = now,
                                isRead = false,
                            )
                        },
                    )
                    userDatabase.scheduleChangeDao().deleteOlderThan(studentId, now - 14L * 24 * 60 * 60_000L)
                }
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
                recordSyncSuccess(key)
                SyncWeekResult(error = null, changes = changes)
            }
            is DiaryResult.Failure -> {
                recordSyncError(result.error, key)
                SyncWeekResult(error = result.error)
            }
        }
    }

    override suspend fun syncGrades(
        studentId: String,
        period: Period,
        detectNewGrades: Boolean,
        force: Boolean,
    ): SyncGradesResult {
        val key = "grades:$studentId:${period.id}"
        if (!force && isFresh(key, TTL_GRADES_MS)) {
            return SyncGradesResult(error = null, newGrades = emptyList(), skippedAsFresh = true)
        }
        val provider = activeProvider()
        val source = provider.remoteSource
        val previousIds = if (detectNewGrades) {
            database.gradeDao().getGradeIdsForPeriod(studentId, period.id).toSet()
        } else {
            emptySet()
        }

        val result = source.fetchGrades(studentId, period.id, period.startDate, period.endDate)
        return when (result) {
            is DiaryResult.Success -> {
                val incoming = result.data
                val prefs = preferencesStore.getPreferences()
                val overrides = userDatabase.gradeWeightDao().getAll().associate { it.gradeId to it.weight }
                val weightedIncoming = incoming.map { it.applyWeights(overrides, prefs.workTypeWeights) }
                val newNumeric = if (detectNewGrades && previousIds.isNotEmpty()) {
                    weightedIncoming.filter { it.id !in previousIds && it.isNumeric }
                } else {
                    emptyList()
                }
                val newRemarks = if (detectNewGrades && previousIds.isNotEmpty()) {
                    weightedIncoming.filter { it.id !in previousIds && it.isRemark }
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
                if (provider.descriptor.capabilities.supportsFinalGrades) {
                    val finalsResult = source.fetchFinalGrades(studentId, period.id)
                    if (finalsResult is DiaryResult.Success) {
                        database.gradeDao().replaceFinalForPeriod(
                            studentId = studentId,
                            periodId = period.id,
                            items = finalsResult.data.map { it.toEntity(studentId) },
                        )
                    }
                }
                recordSyncSuccess(key)
                SyncGradesResult(error = null, newGrades = newNumeric, newRemarks = newRemarks)
            }
            is DiaryResult.Failure -> {
                recordSyncError(result.error, key)
                SyncGradesResult(error = result.error, newGrades = emptyList())
            }
        }
    }

    override suspend fun syncHomework(
        studentId: String,
        from: LocalDate,
        to: LocalDate,
        force: Boolean,
        detectNew: Boolean,
    ): SyncHomeworkResult {
        val key = "hw:$studentId:$from:$to"
        if (!force && isFresh(key, TTL_HOMEWORK_MS)) {
            return SyncHomeworkResult(error = null, skippedAsFresh = true)
        }
        val prevIds = if (detectNew) {
            database.homeworkDao().getHomeworksSnapshot(studentId, from.toEpochDay(), to.toEpochDay())
                .map { it.id }
                .toSet()
        } else {
            emptySet()
        }
        val result = activeSource().fetchHomework(studentId, from, to)
        return when (result) {
            is DiaryResult.Success -> {
                val incoming = result.data
                val newHomeworks = if (detectNew && prevIds.isNotEmpty()) {
                    incoming.filter { it.id !in prevIds && it.isMeaningful }
                } else {
                    emptyList()
                }
                database.homeworkDao().replaceHomeworksInRange(
                    studentId = studentId,
                    fromEpochDay = from.toEpochDay(),
                    toEpochDay = to.toEpochDay(),
                    items = incoming.map { it.toEntity(studentId) },
                )
                recordSyncSuccess(key)
                SyncHomeworkResult(error = null, newHomeworks = newHomeworks)
            }
            is DiaryResult.Failure -> {
                recordSyncError(result.error, key)
                SyncHomeworkResult(error = result.error)
            }
        }
    }

    @Volatile
    private var lastBootstrappedStudentId: String? = null
    private var lastBootstrapAtMillis: Long = 0L

    override suspend fun bootstrapStudent(studentId: String, force: Boolean): DiaryError? {
        val now = System.currentTimeMillis()
        if (!force && lastBootstrappedStudentId == studentId && now - lastBootstrapAtMillis < 120_000L) {
            return null
        }
        lastBootstrappedStudentId = studentId
        lastBootstrapAtMillis = now
        val periodsResult = syncPeriods(studentId, force = force)
        val periods = periodsResult.getOrNull().orEmpty().filter { it.type != PeriodType.VACATION }
        val periodsError = periodsResult.errorOrNull()

        val monday = DateFormatting.mondayOf(LocalDate.now())
        val weekError = syncWeek(studentId, monday, force = force).error
        syncWeek(studentId, monday.plusWeeks(1), force = force)
        syncWeek(studentId, monday.minusWeeks(1), force = force)

        val currentPeriod = periods.firstOrNull { it.isCurrent } ?: periods.firstOrNull()
        val yearPeriod = periods.firstOrNull { it.type == PeriodType.YEAR }
        val gradesError = (yearPeriod ?: currentPeriod)?.let {
            syncGrades(studentId, it, detectNewGrades = false, force = force).error
        }
        val provider = activeProvider()
        if (provider.descriptor.capabilities.supportsFinalGrades && currentPeriod != null && currentPeriod.id != yearPeriod?.id) {
            val finals = provider.remoteSource.fetchFinalGrades(studentId, currentPeriod.id)
            if (finals is DiaryResult.Success && finals.data.isNotEmpty()) {
                database.gradeDao().replaceFinalForPeriod(
                    studentId = studentId,
                    periodId = currentPeriod.id,
                    items = finals.data.map { it.toEntity(studentId) },
                )
            }
        }
        val hwError = syncHomework(studentId, monday.minusDays(14), monday.plusDays(21), force = force).error
        syncTeachers(studentId, force = force)
        return weekError ?: gradesError ?: hwError ?: periodsError
    }

    override suspend fun markScheduleChangesRead(studentId: String) {
        userDatabase.scheduleChangeDao().markAllRead(studentId)
    }

    override suspend fun toggleHomeworkCompleted(homeworkId: String, isCompleted: Boolean) {
        userDatabase.userHomeworkDao().upsertCheck(
            HomeworkCheckEntity(
                homeworkId = homeworkId,
                isCompleted = isCompleted,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    override suspend fun setGradeWeightOverride(gradeId: String, weight: Double) {
        val safeWeight = weight.coerceIn(0.5, 5.0)
        userDatabase.gradeWeightDao().upsert(
            GradeWeightOverrideEntity(
                gradeId = gradeId,
                weight = safeWeight,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    override suspend fun saveLessonNote(lessonId: String, text: String, reminderAtEpochMillis: Long?) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() && reminderAtEpochMillis == null) {
            userDatabase.lessonNoteDao().delete(lessonId)
        } else {
            userDatabase.lessonNoteDao().upsert(
                LessonNoteEntity(
                    lessonId = lessonId,
                    text = trimmed,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                    reminderAtEpochMillis = reminderAtEpochMillis,
                ),
            )
        }
    }

    override suspend fun addPersonalAttachment(
        ownerKind: String,
        ownerId: String,
        localPath: String,
        displayName: String,
    ) {
        userDatabase.personalAttachmentDao().upsert(
            PersonalAttachmentEntity(
                id = "patt-${UUID.randomUUID()}",
                ownerKind = ownerKind,
                ownerId = ownerId,
                localPath = localPath,
                displayName = displayName,
                createdAtEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    override suspend fun deletePersonalAttachment(id: String) {
        userDatabase.personalAttachmentDao().delete(id)
    }

    override suspend fun setBellProfileForDate(date: LocalDate, profileId: String?) {
        if (profileId.isNullOrBlank()) {
            userDatabase.bellProfileDateDao().delete(date.toEpochDay())
        } else {
            userDatabase.bellProfileDateDao().upsert(BellProfileDateEntity(date.toEpochDay(), profileId))
        }
    }

    override suspend fun movePersonalHomeworkToDate(homeworkId: String, newDate: LocalDate) {
        userDatabase.userHomeworkDao().movePersonalHomeworkDate(homeworkId, newDate.toEpochDay())
    }

    override suspend fun buildDiagnosticReport(studentId: String?): String {
        val meta = database.syncMetaDao().getMeta(GLOBAL_META_KEY)
        val overrides = userDatabase.gradeWeightDao().getAll().size
        val notes = userDatabase.lessonNoteDao().getAll().size
        val prefs = preferencesStore.getPreferences()
        val portal = activePortalDescriptor()
        val periodsCount = studentId?.let { database.periodDao().getPeriods(it).size } ?: 0
        val teachersCount = studentId?.let { database.teacherDao().observeTeachers(it).firstOrNull()?.size } ?: 0
        val gradesCount = studentId?.let { database.gradeDao().observeAllGrades(it).firstOrNull()?.size } ?: 0
        val hwCount = studentId?.let { database.homeworkDao().observeHomeworks(it).firstOrNull()?.size } ?: 0
        val lastOk = meta?.lastSuccessEpochMillis?.let { DateFormatting.formatEpochMillisTime(it) } ?: "—"
        return buildString {
            appendLine("Гранит — диагностический отчёт")
            appendLine("Портал: ${portal.shortName} (${portal.id})")
            appendLine("БД кэша / пользователя: v1 / v1 (разделены)")
            appendLine("Расширенный режим: ${if (prefs.advancedModeEnabled) "вкл" else "выкл"}")
            appendLine("Периоды (включая каникулы): $periodsCount")
            appendLine("Оценки: $gradesCount")
            appendLine("ДЗ: $hwCount")
            appendLine("Учителя: $teachersCount")
            appendLine("Коэффициенты по типам работ: ${prefs.workTypeWeights.size}")
            appendLine("Индивидуальные коэффициенты: $overrides")
            appendLine("Заметки к урокам: $notes")
            appendLine("Последняя синхронизация: $lastOk")
            appendLine("Последняя ошибка: ${meta?.lastErrorType ?: "нет"}")
        }
    }

    override suspend fun exportBackupJson(studentId: String): String {
        val checks = userDatabase.userHomeworkDao().getAllChecks()
        val personal = userDatabase.userHomeworkDao().getAllPersonalHomeworks(studentId)
        val notes = userDatabase.lessonNoteDao().getAll()
        val overrides = userDatabase.gradeWeightDao().getAll()
        val prefs = preferencesStore.getPreferences()
        val payload = GranitBackupPayload(
            homeworkChecks = checks.map { BackupCheckItem(it.homeworkId, it.isCompleted, it.updatedAtEpochMillis) },
            personalHomeworks = personal.map {
                BackupPersonalHwItem(it.id, it.subjectId, it.subjectName, it.dateEpochDay, it.text, it.createdAtEpochMillis)
            },
            lessonNotes = notes.map {
                BackupLessonNoteItem(it.lessonId, it.text, it.updatedAtEpochMillis, it.reminderAtEpochMillis)
            },
            gradeWeightOverrides = overrides.map {
                BackupWeightItem(it.gradeId, it.weight, it.updatedAtEpochMillis)
            },
            workTypeWeights = prefs.workTypeWeights,
        )
        return backupJson.encodeToString(payload)
    }

    override suspend fun importBackupJson(studentId: String, rawJson: String): Result<Int> = try {
        val payload = backupJson.decodeFromString<GranitBackupPayload>(rawJson)
        var restored = 0
        payload.homeworkChecks.forEach {
            userDatabase.userHomeworkDao().upsertCheck(HomeworkCheckEntity(it.homeworkId, it.isCompleted, it.updatedAt))
            restored++
        }
        payload.personalHomeworks.forEach {
            userDatabase.userHomeworkDao().upsertPersonalHomework(
                PersonalHomeworkEntity(it.id, studentId, it.subjectId, it.subjectName, it.dateEpochDay, it.text, it.createdAt),
            )
            restored++
        }
        payload.lessonNotes.forEach {
            userDatabase.lessonNoteDao().upsert(LessonNoteEntity(it.lessonId, it.text, it.updatedAt, it.reminderAt))
            restored++
        }
        payload.gradeWeightOverrides.forEach {
            userDatabase.gradeWeightDao().upsert(GradeWeightOverrideEntity(it.gradeId, it.weight, it.updatedAt))
            restored++
        }
        payload.workTypeWeights.forEach { (k, v) ->
            preferencesStore.setWorkTypeWeight(k, v)
            restored++
        }
        Result.success(restored)
    } catch (e: Exception) {
        android.util.Log.w("GranitBackup", "importBackupJson failed: ${e.javaClass.simpleName}")
        Result.failure(e)
    }

    override suspend fun searchLocal(studentId: String, query: String): List<DiarySearchHit> {
        val q = query.trim().lowercase()
        if (q.length < 2) return emptyList()
        val hits = mutableListOf<DiarySearchHit>()
        val today = LocalDate.now()
        val lessons = database.lessonDao().getLessonsInRange(studentId, today.minusDays(180).toEpochDay(), today.plusDays(60).toEpochDay())
        lessons.forEach { l ->
            val topic = l.topic
            if (!topic.isNullOrBlank() && q in topic.lowercase()) {
                hits += DiarySearchHit("topic-${l.id}", SearchHitKind.TOPIC, l.subjectId, l.subjectName, LocalDate.ofEpochDay(l.dateEpochDay), l.id, topic)
            }
        }
        val homeworks = database.homeworkDao().observeHomeworks(studentId).firstOrNull().orEmpty()
        homeworks.forEach { hw ->
            if (q in hw.text.lowercase() || q in hw.subjectName.lowercase()) {
                hits += DiarySearchHit("hw-${hw.id}", SearchHitKind.HOMEWORK, hw.subjectId, hw.subjectName, LocalDate.ofEpochDay(hw.dateEpochDay), hw.lessonId, hw.text)
            }
        }
        val personal = userDatabase.userHomeworkDao().getAllPersonalHomeworks(studentId)
        personal.forEach { hw ->
            if (q in hw.text.lowercase() || q in hw.subjectName.lowercase()) {
                hits += DiarySearchHit("phw-${hw.id}", SearchHitKind.HOMEWORK, hw.subjectId, hw.subjectName, LocalDate.ofEpochDay(hw.dateEpochDay), null, hw.text)
            }
        }
        val grades = database.gradeDao().observeAllGrades(studentId).firstOrNull().orEmpty()
        grades.forEach { g ->
            val comment = g.comment
            if (!comment.isNullOrBlank() && q in comment.lowercase()) {
                hits += DiarySearchHit("grd-${g.id}", SearchHitKind.COMMENT, g.subjectId, g.subjectName, LocalDate.ofEpochDay(g.dateEpochDay), g.lessonId, "${g.rawValue}: $comment")
            }
        }
        val lessonById = lessons.associateBy { it.id }
        val notes = userDatabase.lessonNoteDao().getAll()
        notes.forEach { n ->
            if (q in n.text.lowercase()) {
                val l = lessonById[n.lessonId]
                hits += DiarySearchHit(
                    id = "note-${n.lessonId}",
                    kind = SearchHitKind.NOTE,
                    subjectId = l?.subjectId,
                    subjectName = l?.subjectName ?: "Урок",
                    date = l?.let { LocalDate.ofEpochDay(it.dateEpochDay) },
                    lessonId = n.lessonId,
                    snippet = n.text,
                )
            }
        }
        return hits.sortedByDescending { it.date ?: LocalDate.MIN }.take(50)
    }

    private fun Grade.applyWeights(
        overrides: Map<String, Double>,
        workTypeWeights: Map<String, Double>,
    ): Grade {
        val resolved = WorkTypeWeights.resolveWeight(
            workType = workType,
            portalWeight = weight,
            workTypeWeights = workTypeWeights,
            gradeOverrideWeight = overrides[id],
        )
        return if (kotlin.math.abs(resolved - weight) < 0.0001) this else copy(weight = resolved)
    }

    private fun detectScheduleChanges(
        previous: List<Lesson>,
        incoming: List<Lesson>,
    ): List<ScheduleChange> {
        val today = LocalDate.now()
        val relevantRange = today..today.plusDays(6)
        val prevMap = previous.filter { it.date in relevantRange }.associateBy { it.date to it.number }
        val nextMap = incoming.filter { it.date in relevantRange }.associateBy { it.date to it.number }
        val changes = mutableListOf<ScheduleChange>()
        for ((key, next) in nextMap) {
            val prev = prevMap[key]
            when {
                prev == null -> changes += ScheduleChange(
                    date = next.date,
                    lessonNumber = next.number,
                    subjectId = next.subjectId,
                    subjectName = next.subjectName,
                    description = "Добавлен ${next.number}-й урок: ${next.subjectName}",
                )
                !prev.isCancelled && next.isCancelled -> changes += ScheduleChange(
                    date = next.date,
                    lessonNumber = next.number,
                    subjectId = next.subjectId,
                    subjectName = next.subjectName,
                    description = "Урок отменён: ${next.subjectName}",
                )
                !prev.subjectName.equals(next.subjectName, ignoreCase = true) -> changes += ScheduleChange(
                    date = next.date,
                    lessonNumber = next.number,
                    subjectId = next.subjectId,
                    subjectName = next.subjectName,
                    description = "Замена: вместо «${prev.subjectName}» — «${next.subjectName}»",
                )
                prev.room != next.room && !next.room.isNullOrBlank() -> changes += ScheduleChange(
                    date = next.date,
                    lessonNumber = next.number,
                    subjectId = next.subjectId,
                    subjectName = next.subjectName,
                    description = "Новый кабинет: каб. ${next.room}",
                )
            }
        }
        return changes
    }

    override suspend fun addPersonalHomework(
        studentId: String,
        subjectId: String,
        subjectName: String,
        date: LocalDate,
        text: String,
        existingId: String?,
    ) {
        val id = existingId?.takeIf { it.isNotBlank() } ?: "personal-${UUID.randomUUID()}"
        userDatabase.userHomeworkDao().upsertPersonalHomework(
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
        userDatabase.userHomeworkDao().deletePersonalHomework(homeworkId)
        userDatabase.personalAttachmentDao().deleteForOwner("homework", homeworkId)
    }

    private suspend fun isFresh(key: String, ttlMillis: Long): Boolean {
        val meta = database.syncMetaDao().getMeta(key) ?: return false
        val lastOk = meta.lastSuccessEpochMillis ?: return false
        return System.currentTimeMillis() - lastOk < ttlMillis
    }

    private suspend fun recordSyncSuccess(key: String? = null) {
        val now = System.currentTimeMillis()
        database.syncMetaDao().upsert(
            SyncMetaEntity(
                key = GLOBAL_META_KEY,
                lastSuccessEpochMillis = now,
                lastAttemptEpochMillis = now,
                lastErrorType = null,
            ),
        )
        if (key != null) {
            database.syncMetaDao().upsert(
                SyncMetaEntity(
                    key = key,
                    lastSuccessEpochMillis = now,
                    lastAttemptEpochMillis = now,
                    lastErrorType = null,
                ),
            )
        }
    }

    private suspend fun recordSyncError(error: DiaryError, key: String? = null) {
        val existing = database.syncMetaDao().getMeta(GLOBAL_META_KEY)
        val encoded = encodeError(error)
        database.syncMetaDao().upsert(
            SyncMetaEntity(
                key = GLOBAL_META_KEY,
                lastSuccessEpochMillis = existing?.lastSuccessEpochMillis,
                lastAttemptEpochMillis = System.currentTimeMillis(),
                lastErrorType = encoded,
            ),
        )
        if (key != null) {
            val prevKey = database.syncMetaDao().getMeta(key)
            database.syncMetaDao().upsert(
                SyncMetaEntity(
                    key = key,
                    lastSuccessEpochMillis = prevKey?.lastSuccessEpochMillis,
                    lastAttemptEpochMillis = System.currentTimeMillis(),
                    lastErrorType = encoded,
                ),
            )
        }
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
        const val TTL_WEEK_MS = 10 * 60_000L
        const val TTL_GRADES_MS = 10 * 60_000L
        const val TTL_HOMEWORK_MS = 10 * 60_000L
        const val TTL_TEACHERS_MS = 6 * 60 * 60_000L
        const val TTL_PERIODS_MS = 6 * 60 * 60_000L
    }
}

private data class LessonPrefsSlice(
    val workTypeWeights: Map<String, Double>,
    val customBellsEnabled: Boolean,
    val customBells: List<ru.granit.diary.core.model.entity.BellSlot>,
    val bellProfiles: List<BellProfile>,
    val saturdayProfileId: String?,
)
