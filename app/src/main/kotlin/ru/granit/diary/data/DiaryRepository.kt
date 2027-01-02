package ru.granit.diary.data

import ru.granit.diary.provider.spb.SpbPortalProvider
import androidx.room.withTransaction
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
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
import ru.granit.diary.core.model.contract.map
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
import ru.granit.diary.core.storage.db.entity.UserOwner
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

internal fun aggregateSyncMeta(rows: List<SyncMetaEntity>, studentId: String?): SyncMetaEntity {
    val relevant = rows.filter {
        it.key == "global" || (studentId != null && it.key.split(':', limit = 3).getOrNull(1) == studentId)
    }
    val error = relevant.firstOrNull { it.lastErrorType == "SESSION_EXPIRED" }
        ?: relevant.firstOrNull { it.lastErrorType != null }
    return SyncMetaEntity(
        key = "global",
        lastSuccessEpochMillis = relevant.mapNotNull { it.lastSuccessEpochMillis }.maxOrNull(),
        lastAttemptEpochMillis = relevant.firstOrNull()?.lastAttemptEpochMillis,
        lastErrorType = error?.lastErrorType,
    )
}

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
    val lessonId: String,
    val date: LocalDate,
    val lessonNumber: Int,
    val subjectId: String,
    val subjectName: String,
    val description: String,
) {
    fun journalId(providerId: String, studentId: String): String =
        "${providerId}_${studentId}_${date.toEpochDay()}_${lessonNumber}_${lessonId}_${description.hashCode()}"
}

internal fun detectScheduleChanges(
    previous: List<Lesson>,
    incoming: List<Lesson>,
): List<ScheduleChange> {
    val today = AppClock.today.value
    val relevantRange = today..today.plusDays(6)
    val prevMap = previous.filter { it.date in relevantRange }.associateBy { it.id }.toMutableMap()
    val nextMap = incoming.filter { it.date in relevantRange }.associateBy { it.id }
    val unmatched = prevMap.values.filter { it.id !in nextMap }.groupBy { it.date to it.number }
    val added = nextMap.values.filter { it.id !in prevMap }.groupBy { it.date to it.number }
    val changes = mutableListOf<ScheduleChange>()
    for (next in nextMap.values) {
        val slot = next.date to next.number
        val prev = prevMap.remove(next.id) ?: if (added[slot]?.size == 1) {
            unmatched[slot]?.singleOrNull()?.let { prevMap.remove(it.id) }
        } else null
        when {
            prev == null -> changes += ScheduleChange(
                lessonId = next.id,
            date = next.date,
                lessonNumber = next.number,
                subjectId = next.subjectId,
                subjectName = next.subjectName,
                description = "Добавлен ${next.number}-й урок: ${next.subjectName}",
            )
            !prev.isCancelled && next.isCancelled -> changes += ScheduleChange(
                lessonId = next.id,
            date = next.date,
                lessonNumber = next.number,
                subjectId = next.subjectId,
                subjectName = next.subjectName,
                description = "Урок отменён: ${next.subjectName}",
            )
            !prev.subjectName.equals(next.subjectName, ignoreCase = true) -> changes += ScheduleChange(
                lessonId = next.id,
            date = next.date,
                lessonNumber = next.number,
                subjectId = next.subjectId,
                subjectName = next.subjectName,
                description = "Замена: вместо «${prev.subjectName}» — «${next.subjectName}»",
            )
            prev.room != next.room && !next.room.isNullOrBlank() -> changes += ScheduleChange(
                lessonId = next.id,
            date = next.date,
                lessonNumber = next.number,
                subjectId = next.subjectId,
                subjectName = next.subjectName,
                description = "Новый кабинет: каб. ${next.room}",
            )
        }
    }
    for (previousLesson in prevMap.values) {
        if (!previousLesson.isCancelled) {
            changes += ScheduleChange(
                lessonId = previousLesson.id,
                date = previousLesson.date,
                lessonNumber = previousLesson.number,
                subjectId = previousLesson.subjectId,
                subjectName = previousLesson.subjectName,
                description = "Урок удалён: ${previousLesson.subjectName}",
            )
        }
    }
    return changes
}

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
    fun observeDayNotes(studentId: String): Flow<Map<Long, String>>
    fun observeGradeNotes(): Flow<Map<String, String>>
    fun observePersonalAttachments(ownerKind: String, ownerId: String): Flow<List<PersonalAttachmentEntity>>
    fun observeAllPersonalAttachments(): Flow<List<PersonalAttachmentEntity>>
    fun observeScheduleChanges(studentId: String): Flow<List<ScheduleChangeEntity>>
    fun observeUnreadChangesCount(studentId: String): Flow<Int>
    fun observeBellProfileDates(studentId: String? = null): Flow<Map<Long, String>>
    fun observeFinalGrades(studentId: String, periodId: String): Flow<List<FinalGrade>>
    fun observeAllFinalGrades(studentId: String): Flow<List<FinalGrade>>
    fun observeAllHomework(studentId: String): Flow<List<Homework>>
    fun observeSubjects(studentId: String): Flow<List<SubjectOption>>
    fun observeSyncStatus(): Flow<SyncStatus>

    suspend fun getSession(): SessionCredentials?
    suspend fun activePortalDescriptor(): PortalDescriptor
    suspend fun downloadAttachment(url: String, fallbackName: String): DiaryResult<DownloadedFile>
    suspend fun getLessonsForDate(studentId: String, date: LocalDate): List<Lesson>
    suspend fun getLessonsInRange(studentId: String, from: LocalDate, to: LocalDate): List<Lesson>
    suspend fun getGradesByIds(studentId: String, ids: Collection<String>): List<Grade>
    suspend fun getHomeworksForDate(studentId: String, date: LocalDate): List<Homework>
    suspend fun getNotesWithReminders(): List<LessonNoteEntity>
    suspend fun authenticate(session: SessionCredentials): DiaryResult<List<Student>>
    suspend fun selectStudent(studentId: String)
    suspend fun clearSessionAndCache()
    suspend fun clearCacheOnly()

    suspend fun syncStudents(): DiaryResult<List<Student>>
    suspend fun syncTeachers(studentId: String, force: Boolean = false): DiaryResult<List<Teacher>>
    suspend fun syncPeriods(studentId: String, force: Boolean = false): DiaryResult<List<Period>>
    suspend fun syncWeek(
        studentId: String,
        weekStart: LocalDate,
        force: Boolean = false,
        detectChanges: Boolean = false,
        queueNotifications: Boolean = false,
    ): SyncWeekResult
    suspend fun syncGrades(
        studentId: String,
        period: Period,
        detectNewGrades: Boolean = true,
        force: Boolean = false,
        queueNotifications: Boolean = false,
    ): SyncGradesResult
    suspend fun syncYearlyFinalGrades(studentId: String, force: Boolean = false): DiaryResult<List<FinalGrade>>
    suspend fun syncHomework(
        studentId: String,
        from: LocalDate,
        to: LocalDate,
        force: Boolean = false,
        detectNew: Boolean = false,
        queueNotifications: Boolean = false,
    ): SyncHomeworkResult
    suspend fun bootstrapStudent(studentId: String, force: Boolean = false): DiaryError?
    suspend fun markScheduleChangesRead(studentId: String)

    suspend fun toggleHomeworkCompleted(homeworkId: String, isCompleted: Boolean, homeworkKind: String = "portal", studentId: String? = null)
    suspend fun setGradeWeightOverride(gradeId: String, weight: Double)
    suspend fun setGradeWeightOverrides(gradeIds: Set<String>, weight: Double)
    suspend fun clearGradeWeightOverrides()
    suspend fun clearSessionExpiredError()
    suspend fun saveLessonNote(lessonId: String, text: String, reminderAtEpochMillis: Long? = null)
    suspend fun saveDayNote(studentId: String, date: LocalDate, text: String)
    suspend fun saveGradeNote(gradeId: String, text: String)
    suspend fun getLessonNotesForStudent(studentId: String): Map<String, LessonNoteEntity>
    suspend fun importLessonNotes(notes: List<LessonNoteEntity>): Int
    suspend fun addPersonalAttachment(ownerKind: String, ownerId: String, localPath: String, displayName: String)
    suspend fun restorePersonalAttachment(entity: PersonalAttachmentEntity)
    suspend fun getAttachmentsForOwner(ownerKind: String, ownerId: String): List<PersonalAttachmentEntity>
    suspend fun deletePersonalAttachment(id: String)
    suspend fun referencedPhotoPaths(): Set<String>
    suspend fun pruneMissingAttachments(): Int
    suspend fun setBellProfileForDate(date: LocalDate, profileId: String?, studentId: String? = null)
    suspend fun movePersonalHomeworkToDate(homeworkId: String, newDate: LocalDate)
    suspend fun buildDiagnosticReport(studentId: String?): String
    suspend fun exportBackupJson(studentId: String, includePhotos: Boolean = false): String
    suspend fun importBackupJson(
        studentId: String,
        rawJson: String,
        stagedPhotos: Map<String, File> = emptyMap(),
        photoDir: File? = null,
    ): Result<BackupImportResult>
    suspend fun loadSearchIndex(studentId: String): DiarySearchIndex
    suspend fun addPersonalHomework(
        studentId: String,
        subjectId: String,
        subjectName: String,
        date: LocalDate,
        text: String,
        existingId: String? = null,
        isInProgress: Boolean = false,
        isHighPriority: Boolean = false,
        seriesId: String? = null,
    )

    suspend fun addPersonalHomeworkSeries(
        studentId: String, subjectId: String, subjectName: String, dates: List<LocalDate>, text: String,
    )

    suspend fun updatePersonalHomeworkStatus(
        studentId: String,
        homework: Homework,
        isInProgress: Boolean,
        isHighPriority: Boolean,
    )
    suspend fun deletePersonalHomework(homeworkId: String): DeletedHomework?
    suspend fun restorePersonalHomework(snapshot: DeletedHomework)
    suspend fun deletePersonalHomeworkSeries(seriesId: String): DeletedSeries
}

/**
 * Offline-First координатор:
 * - UI и виджеты читают данные только из Room Flow (`DiaryDatabase` + `UserDatabase`).
 * - Сетевые запросы делегируются активному `PortalProvider` из `PortalRegistry`
 *   (никакого хардкода конкретного регионального портала).
 */
class DiaryRepositoryImpl internal constructor(
    private val database: DiaryDatabase,
    private val userDatabase: UserDatabase,
    private val notesRepository: LessonNotesRepository,
    private val sessionStorage: SessionStorage,
    private val preferencesStore: UserPreferencesStore,
    private val portalRegistry: PortalRegistry,
    private val appStateStore: ru.granit.diary.core.storage.prefs.AppStateStore,
) : DiaryRepository {

    private val syncMutex = Mutex()
    private val bootstrapMutex = Mutex()
    @Volatile
    private var runningSync: Job? = null
    @Volatile
    private var sessionGeneration = 0L

    private suspend fun <T> syncOperation(stale: T, operation: suspend () -> T): T {
        val generation = sessionGeneration
        return syncMutex.withLock {
            if (generation != sessionGeneration || sessionStorage.getSession() == null) return@withLock stale
            coroutineScope {
                runningSync = coroutineContext.job
                try {
                    operation()
                } finally {
                    runningSync = null
                }
            }
        }
    }

    private val attachmentsRepository = AttachmentsRepository(userDatabase)
    private val homeworkRepository = HomeworkRepository(database, userDatabase, attachmentsRepository)
    private val scheduleSyncService = ScheduleSyncService(
        database = database,
        userDatabase = userDatabase,
        isFresh = ::isFresh,
        recordSuccess = ::recordSyncSuccess,
        recordError = ::recordSyncError,
        detectChanges = ::detectScheduleChanges,
        ttlWeekMs = TTL_WEEK_MS,
    )
    private val gradesSyncService = GradesSyncService(
        appStateStore = appStateStore,
        database = database,
        userDatabase = userDatabase,
        preferencesStore = preferencesStore,
        isFresh = ::isFresh,
        recordSuccess = ::recordSyncSuccess,
        recordError = ::recordSyncError,
        applyWeights = { grade, overrides, workTypeWeights, useDefaultTypeWeights ->
            grade.applyWeights(overrides, workTypeWeights, useDefaultTypeWeights)
        },
        ttlGradesMs = TTL_GRADES_MS,
        ttlYearlyFinalsMs = TTL_YEARLY_FINALS_MS,
    )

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
                emptyList()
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

    private fun SessionCredentials.owner(studentId: String?): UserOwner? {
        val id = studentId ?: selectedStudentId
        if (id.isNullOrBlank() || resolvedProviderId.isBlank()) return null
        return UserOwner(resolvedProviderId, id)
    }

    private suspend fun requireOwner(studentId: String? = null): UserOwner =
        requireNotNull(getSession()?.owner(studentId))

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun <T> observeOwned(
        studentId: String? = null,
        empty: T,
        source: (UserOwner) -> Flow<T>,
    ): Flow<T> = sessionFlow.map { it?.owner(studentId) }.distinctUntilChanged().flatMapLatest { owner ->
        if (owner == null) flowOf(empty) else source(owner)
    }

    override fun observeBellProfileDates(studentId: String?): Flow<Map<Long, String>> =
        observeOwned(studentId, emptyMap()) { owner ->
            userDatabase.bellProfileDateDao().observeForStudent(owner.portalId, owner.studentId)
                .map { list -> list.associate { it.dateEpochDay to it.profileId } }
        }

    private fun observeLessonPrefsSlice() =
        preferencesStore.preferencesFlow
            .map { prefs ->
                LessonPrefsSlice(
                    workTypeWeights = prefs.workTypeWeights,
                    useDefaultTypeWeights = prefs.useDefaultTypeWeights,
                    customBellsEnabled = prefs.customBellsEnabled,
                    customBells = prefs.customBells,
                    bellProfiles = prefs.bellProfiles,
                    saturdayProfileId = prefs.saturdayProfileId,
                )
            }
            .distinctUntilChanged()

    override fun observeLessonsForDate(studentId: String, date: LocalDate): Flow<List<Lesson>> =
        observeLessonsInRange(studentId, date, date)

    override fun observeLessonsInRange(
        studentId: String,
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<Lesson>> {
        val fromDay = from.toEpochDay()
        val toDay = to.toEpochDay()
        val settingsTriple = combine(
            observeWeights(studentId),
            observeLessonPrefsSlice(),
            observeBellProfileDates(studentId),
        ) { w, p, bd -> Triple(w, p, bd) }

        return combine(
            database.lessonDao().observeLessonsInRange(studentId, fromDay, toDay),
            database.gradeDao().observeGradesInRange(studentId, fromDay, toDay),
            database.homeworkDao().observeHomeworksInRange(studentId, fromDay, toDay),
            observeOwned(studentId, emptyList()) { owner ->
                userDatabase.userHomeworkDao().observeChecks(owner.portalId, owner.studentId)
            },
            settingsTriple,
        ) { lessons, grades, homeworks, checks, (overrides, prefs, bellDates) ->
            val checkMap = checks.filter { it.homeworkKind == "portal" }.associate { it.homeworkId to it.isCompleted }
            val uniqueLessons = lessons.groupBy { it.dateEpochDay to it.subjectId }
                .mapValues { (_, entries) -> entries.singleOrNull()?.id }
            val gradesByLesson = grades.groupBy {
                it.lessonId ?: uniqueLessons[it.dateEpochDay to it.subjectId]
            }
            val homeworkByLesson = homeworks.groupBy {
                it.lessonId ?: uniqueLessons[it.dateEpochDay to it.subjectId]
            }
            val mapped = lessons.map { lesson ->
                val lessonGrades = gradesByLesson[lesson.id].orEmpty()
                    .map { it.toDomain().applyWeights(overrides, prefs.workTypeWeights, prefs.useDefaultTypeWeights) }
                val matchedHw = homeworkByLesson[lesson.id]?.firstOrNull()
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

    override fun observeGradeWeightOverrides(): Flow<Map<String, Double>> = observeWeights(null)

    private fun observeWeights(studentId: String?): Flow<Map<String, Double>> =
        observeOwned(studentId, emptyMap()) { owner ->
            userDatabase.gradeWeightDao().observeAll(owner.portalId, owner.studentId)
                .map { list -> list.associate { it.gradeId to it.weight } }
        }

    override fun observeLessonNotes(): Flow<Map<String, String>> =
        observeOwned(empty = emptyMap(), source = notesRepository::observeLessonNotes)

    override fun observeLessonNoteEntities(): Flow<Map<String, LessonNoteEntity>> =
        observeOwned(empty = emptyMap(), source = notesRepository::observeLessonNoteEntities)

    override fun observeDayNotes(studentId: String): Flow<Map<Long, String>> =
        observeOwned(studentId, emptyMap(), notesRepository::observeDayNotes)

    override fun observeGradeNotes(): Flow<Map<String, String>> =
        observeOwned(empty = emptyMap(), source = notesRepository::observeGradeNotes)

    override fun observePersonalAttachments(ownerKind: String, ownerId: String): Flow<List<PersonalAttachmentEntity>> =
        observeOwned(empty = emptyList()) { attachmentsRepository.observeForOwner(it, ownerKind, ownerId) }

    override fun observeAllPersonalAttachments(): Flow<List<PersonalAttachmentEntity>> =
        observeOwned(empty = emptyList(), source = attachmentsRepository::observeAll)

    override fun observeScheduleChanges(studentId: String): Flow<List<ScheduleChangeEntity>> =
        observeOwned(studentId, emptyList()) { userDatabase.scheduleChangeDao().observeChanges(it.portalId, it.studentId) }

    override fun observeUnreadChangesCount(studentId: String): Flow<Int> =
        observeOwned(studentId, 0) { userDatabase.scheduleChangeDao().observeUnreadCount(it.portalId, it.studentId) }

    private fun observeWorkTypePrefs(): Flow<Pair<Map<String, Double>, Boolean>> =
        preferencesStore.preferencesFlow
            .map { it.workTypeWeights to it.useDefaultTypeWeights }
            .distinctUntilChanged()

    override fun observeGradesForPeriod(studentId: String, periodId: String): Flow<List<Grade>> =
        combine(
            database.gradeDao().observeGradesForPeriod(studentId, periodId),
            observeWeights(studentId),
            observeWorkTypePrefs(),
        ) { list, overrides, (typeWeights, useDefaults) ->
            list.map { it.toDomain().applyWeights(overrides, typeWeights, useDefaults) }
        }.flowOn(Dispatchers.Default)

    override fun observeGradesInRange(studentId: String, from: LocalDate, to: LocalDate): Flow<List<Grade>> =
        combine(
            database.gradeDao().observeGradesInRange(studentId, from.toEpochDay(), to.toEpochDay()),
            observeWeights(studentId),
            observeWorkTypePrefs(),
        ) { list, overrides, (typeWeights, useDefaults) ->
            list.map { it.toDomain().applyWeights(overrides, typeWeights, useDefaults) }
        }.flowOn(Dispatchers.Default)

    override fun observeGradesForSubject(
        studentId: String,
        subjectId: String,
        periodId: String?,
    ): Flow<List<Grade>> =
        combine(
            database.gradeDao().observeGradesForSubject(studentId, subjectId, periodId),
            observeWeights(studentId),
            observeWorkTypePrefs(),
        ) { list, overrides, (typeWeights, useDefaults) ->
            list.map { it.toDomain().applyWeights(overrides, typeWeights, useDefaults) }
        }.flowOn(Dispatchers.Default)

    override fun observeGradesForSubjectInRange(
        studentId: String,
        subjectId: String,
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<Grade>> =
        combine(
            database.gradeDao().observeGradesForSubjectInRange(studentId, subjectId, from.toEpochDay(), to.toEpochDay()),
            observeWeights(studentId),
            observeWorkTypePrefs(),
        ) { list, overrides, (typeWeights, useDefaults) ->
            list.map { it.toDomain().applyWeights(overrides, typeWeights, useDefaults) }
        }.flowOn(Dispatchers.Default)

    override fun observeFinalGrades(studentId: String, periodId: String): Flow<List<FinalGrade>> =
        database.gradeDao().observeFinalGrades(studentId, periodId)
            .map { list -> list.map { it.toDomain() } }

    override fun observeAllFinalGrades(studentId: String): Flow<List<FinalGrade>> =
        database.gradeDao().observeAllFinalGrades(studentId)
            .map { list -> list.map { it.toDomain() } }

    override fun observeAllHomework(studentId: String): Flow<List<Homework>> =
        observeOwned(studentId, emptyList(), homeworkRepository::observeAllHomework)

    override fun observeSubjects(studentId: String): Flow<List<SubjectOption>> =
        database.lessonDao().observeSubjects(studentId)
            .map { tuples -> tuples.map { SubjectOption(it.subjectId, it.subjectName) } }

    override fun observeSyncStatus(): Flow<SyncStatus> = combine(
        sessionFlow.map { it?.selectedStudentId }.distinctUntilChanged(),
        database.syncMetaDao().observeAll(),
    ) { studentId, rows ->
        val meta = aggregateSyncMeta(rows, studentId)
        SyncStatus(
            lastSuccessEpochMillis = meta.lastSuccessEpochMillis,
            lastError = meta.lastErrorType?.let(::decodeError),
        )
    }

    override suspend fun getSession(): SessionCredentials? = sessionStorage.getSession()

    override suspend fun getLessonsForDate(studentId: String, date: LocalDate): List<Lesson> =
        observeLessonsForDate(studentId, date).firstOrNull().orEmpty()

    override suspend fun getLessonsInRange(studentId: String, from: LocalDate, to: LocalDate): List<Lesson> =
        observeLessonsInRange(studentId, from, to).firstOrNull().orEmpty()

    override suspend fun getGradesByIds(studentId: String, ids: Collection<String>): List<Grade> =
        database.gradeDao().getGradesByIds(studentId, ids).map { it.toDomain() }

    override suspend fun getHomeworksForDate(studentId: String, date: LocalDate): List<Homework> =
        getSession()?.owner(studentId)?.let { homeworkRepository.getHomeworksForDate(it, date) }.orEmpty()

    override suspend fun getNotesWithReminders(): List<LessonNoteEntity> =
        getSession()?.owner(null)?.let { notesRepository.getNotesWithReminders(it) }.orEmpty()

    override suspend fun authenticate(session: SessionCredentials): DiaryResult<List<Student>> {
        val provider = portalRegistry.get(session.resolvedProviderId)
            ?: return DiaryResult.Failure(DiaryError.SessionExpired)
        val generation = sessionGeneration
        val validated = if (session.isDemoMode) {
            provider.remoteSource.fetchStudents().map { ru.granit.diary.core.model.contract.ValidatedSession(session, it) }
        } else {
            provider.validateSession(session)
        }
        if (validated is DiaryResult.Failure) return validated
        val verified = requireNotNull(validated.getOrNull())
        val students = verified.students
        if (students.isEmpty() || session.selectedStudentId?.let { id -> students.none { it.id == id } } == true) {
            return DiaryResult.Failure(DiaryError.SessionExpired)
        }
        if (generation != sessionGeneration) return DiaryResult.Failure(DiaryError.SessionExpired)
        runningSync?.cancel()
        return syncMutex.withLock {
            if (generation != sessionGeneration) return@withLock DiaryResult.Failure(DiaryError.SessionExpired)
            val previous = sessionStorage.getSession()
            val oldIds = database.studentDao().getStudents().map { it.id }.toSet()
            if (!sessionStorage.compareAndSet(previous, verified.session)) {
                return@withLock DiaryResult.Failure(DiaryError.SessionExpired)
            }
            if (previous?.resolvedProviderId != session.resolvedProviderId || students.map { it.id }.toSet() != oldIds) {
                appStateStore.clearAllPendingNotifications()
                appStateStore.clearLoadedGrades()
                database.clearCachedPortalData()
            }
            sessionGeneration++
            database.syncMetaDao().deleteAll()
            lastBootstrappedStudentId = null
            _selectedPeriodId.value = null
            database.studentDao().replaceForProvider(provider.descriptor.id, students.map { it.toEntity() })
            (provider as? SpbPortalProvider)?.clearDirectoryCache()
            DiaryResult.Success(students)
        }
    }

    override suspend fun selectStudent(studentId: String) {
        _selectedPeriodId.value = null
        sessionStorage.updateSelectedStudent(studentId)
    }

    override suspend fun clearSessionAndCache() {
        sessionGeneration++
        runningSync?.cancel()
        syncMutex.withLock {
            val provider = activeProvider()
            sessionStorage.clearSession()
            (provider as? SpbPortalProvider)?.clearDirectoryCache()
            clearCache()
        }
    }

    override suspend fun clearCacheOnly() {
        sessionGeneration++
        runningSync?.cancel()
        syncMutex.withLock { clearCache() }
    }

    private suspend fun clearCache() {
        lastBootstrappedStudentId = null
        lastBootstrapAtMillis = 0L
        _selectedPeriodId.value = null
        appStateStore.clearAllPendingNotifications()
        appStateStore.clearLoadedGrades()
        database.clearCachedPortalData()
    }

    override suspend fun syncStudents(): DiaryResult<List<Student>> =
        syncOperation(DiaryResult.Failure(DiaryError.SessionExpired)) { fetchStudents() }

    private suspend fun fetchStudents(): DiaryResult<List<Student>> {
        val provider = activeProvider()
        val result = provider.remoteSource.fetchStudents()
        when (result) {
            is DiaryResult.Success -> {
                if (result.data.isNotEmpty()) {
                    database.studentDao().replaceForProvider(provider.descriptor.id, result.data.map { it.toEntity() })
                }
                recordSyncSuccess()
            }
            is DiaryResult.Failure -> recordSyncError(result.error)
        }
        return result
    }

    override suspend fun syncTeachers(studentId: String, force: Boolean): DiaryResult<List<Teacher>> =
        syncOperation(DiaryResult.Failure(DiaryError.SessionExpired)) { fetchTeachers(studentId, force) }

    private suspend fun fetchTeachers(
        studentId: String,
        force: Boolean,
        clearDirectoryCache: Boolean = force,
    ): DiaryResult<List<Teacher>> {
        val provider = activeProvider()
        if (!provider.descriptor.capabilities.supportsTeachers) return DiaryResult.Success(emptyList())
        val key = "teachers:$studentId"
        if (!force && isFresh(key, TTL_TEACHERS_MS)) {
            val cached = database.teacherDao().observeTeachers(studentId).firstOrNull().orEmpty()
            if (cached.isNotEmpty()) return DiaryResult.Success(cached.map { it.toDomain() })
        }
        if (clearDirectoryCache) (provider as? SpbPortalProvider)?.clearDirectoryCache()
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

    override suspend fun syncPeriods(studentId: String, force: Boolean): DiaryResult<List<Period>> =
        syncOperation(DiaryResult.Failure(DiaryError.SessionExpired)) { fetchPeriods(studentId, force) }

    private suspend fun fetchPeriods(
        studentId: String,
        force: Boolean,
        clearDirectoryCache: Boolean = force,
    ): DiaryResult<List<Period>> {
        val key = "periods:$studentId"
        if (!force && isFresh(key, TTL_PERIODS_MS)) {
            val cached = database.periodDao().getPeriods(studentId)
            if (cached.isNotEmpty()) return DiaryResult.Success(cached.map { it.toDomain() })
        }
        val provider = activeProvider()
        if (clearDirectoryCache) (provider as? SpbPortalProvider)?.clearDirectoryCache()
        val result = provider.remoteSource.fetchPeriods(studentId)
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
        queueNotifications: Boolean,
    ): SyncWeekResult = syncOperation(SyncWeekResult(DiaryError.SessionExpired)) {
        fetchWeek(studentId, weekStart, force, detectChanges, queueNotifications)
    }

    private suspend fun fetchWeek(
        studentId: String,
        weekStart: LocalDate,
        force: Boolean,
        detectChanges: Boolean,
        queueNotifications: Boolean,
        clearDirectoryCache: Boolean = force,
    ): SyncWeekResult {
        val provider = activeProvider()
        val prefs = preferencesStore.getPreferences()
        val notify = queueNotifications && prefs.notificationsEnabled && prefs.notifyScheduleChanges
        if (clearDirectoryCache) (provider as? SpbPortalProvider)?.clearDirectoryCache()
        val result = scheduleSyncService.syncWeek(
            provider = provider,
            studentId = studentId,
            weekStart = weekStart,
            force = force,
            detectChangesEnabled = detectChanges || notify,
        )
        if (notify) appStateStore.addPendingNotifications(studentId, result.changes.map {
            "schedule:${it.journalId(provider.descriptor.id, studentId)}"
        })
        return result
    }

    override suspend fun syncGrades(
        studentId: String,
        period: Period,
        detectNewGrades: Boolean,
        force: Boolean,
        queueNotifications: Boolean,
    ): SyncGradesResult = syncOperation(SyncGradesResult(DiaryError.SessionExpired, emptyList())) {
        fetchGrades(studentId, period, detectNewGrades, force, queueNotifications)
    }

    private suspend fun fetchGrades(
        studentId: String,
        period: Period,
        detectNewGrades: Boolean,
        force: Boolean,
        queueNotifications: Boolean,
    ): SyncGradesResult {
        val prefs = preferencesStore.getPreferences()
        val notify = queueNotifications && prefs.notificationsEnabled && (prefs.notifyNewGrades || prefs.notifyRemarks)
        val result = gradesSyncService.syncGrades(
            provider = activeProvider(),
            studentId = studentId,
            period = period,
            detectNewGrades = detectNewGrades || notify,
            force = force,
        )
        if (notify) appStateStore.addPendingNotifications(studentId, buildList {
            if (prefs.notifyNewGrades) result.newGrades.forEach { add("grade:${it.id}") }
            if (prefs.notifyRemarks) result.newRemarks.forEach { add("remark:${it.id}") }
        })
        return result
    }

    override suspend fun syncYearlyFinalGrades(studentId: String, force: Boolean): DiaryResult<List<FinalGrade>> =
        syncOperation(DiaryResult.Failure(DiaryError.SessionExpired)) { fetchYearlyFinalGrades(studentId, force) }

    private suspend fun fetchYearlyFinalGrades(
        studentId: String,
        force: Boolean,
    ): DiaryResult<List<FinalGrade>> = gradesSyncService.syncYearlyFinalGrades(
        provider = activeProvider(),
        studentId = studentId,
        force = force,
    )

    override suspend fun syncHomework(
        studentId: String,
        from: LocalDate,
        to: LocalDate,
        force: Boolean,
        detectNew: Boolean,
        queueNotifications: Boolean,
    ): SyncHomeworkResult = syncOperation(SyncHomeworkResult(DiaryError.SessionExpired)) {
        fetchHomework(studentId, from, to, force, detectNew, queueNotifications)
    }

    private suspend fun fetchHomework(
        studentId: String,
        from: LocalDate,
        to: LocalDate,
        force: Boolean,
        detectNew: Boolean,
        queueNotifications: Boolean,
    ): SyncHomeworkResult {
        val key = "hw:$studentId:$from:$to"
        if (!force && isFresh(key, TTL_HOMEWORK_MS)) {
            return SyncHomeworkResult(error = null, skippedAsFresh = true)
        }
        val prefs = preferencesStore.getPreferences()
        val notify = queueNotifications && prefs.notificationsEnabled && prefs.notifyNewHomework
        val prevIds = if (detectNew || notify) {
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
                val newHomeworks = if ((detectNew || notify) && prevIds.isNotEmpty()) {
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
                if (notify) appStateStore.addPendingNotifications(studentId, newHomeworks.map { "homework:${it.id}" })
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

    override suspend fun bootstrapStudent(studentId: String, force: Boolean): DiaryError? =
        bootstrapMutex.withLock {
            if (sessionStorage.getSession()?.selectedStudentId != studentId) return@withLock DiaryError.SessionExpired
            bootstrap(studentId, force)
        }

    private suspend fun bootstrap(studentId: String, force: Boolean): DiaryError? {
        val now = System.currentTimeMillis()
        if (!force && lastBootstrappedStudentId == studentId && now - lastBootstrapAtMillis in 0 until 120_000L) {
            return null
        }
        val generation = sessionGeneration
        if (force) (activeProvider() as? SpbPortalProvider)?.clearDirectoryCache()
        val periodsResult = syncOperation(DiaryResult.Failure(DiaryError.SessionExpired)) {
            fetchPeriods(studentId, force = force, clearDirectoryCache = false)
        }
        val periods = periodsResult.getOrNull().orEmpty().filter { it.type != PeriodType.VACATION }
        val periodsError = periodsResult.errorOrNull()

        val monday = DateFormatting.mondayOf(AppClock.today.value)
        val weekError = syncOperation(SyncWeekResult(DiaryError.SessionExpired)) {
            fetchWeek(studentId, monday, force = force, detectChanges = false, queueNotifications = false, clearDirectoryCache = false)
        }.error
        val nextError = syncOperation(SyncWeekResult(DiaryError.SessionExpired)) {
            fetchWeek(studentId, monday.plusWeeks(1), force = force, detectChanges = false, queueNotifications = false, clearDirectoryCache = false)
        }.error
        val prevError = syncOperation(SyncWeekResult(DiaryError.SessionExpired)) {
            fetchWeek(studentId, monday.minusWeeks(1), force = force, detectChanges = false, queueNotifications = false, clearDirectoryCache = false)
        }.error

        val currentPeriod = periods.firstOrNull { it.isCurrent } ?: periods.firstOrNull()
        val yearPeriod = periods.firstOrNull { it.type == PeriodType.YEAR }
        val gradesError = (yearPeriod ?: currentPeriod)?.let {
            syncGrades(studentId, it, detectNewGrades = false, force = force).error
        }
        if (generation != sessionGeneration) return DiaryError.SessionExpired
        val provider = activeProvider()
        val finalsError = if (provider.descriptor.capabilities.supportsFinalGrades && currentPeriod != null && currentPeriod.id != yearPeriod?.id) {
            syncOperation<DiaryError?>(DiaryError.SessionExpired) {
                val finals = provider.remoteSource.fetchFinalGrades(
                    studentId = studentId,
                    periodId = currentPeriod.id,
                    from = currentPeriod.startDate,
                    to = currentPeriod.endDate,
                )
                if (finals is DiaryResult.Success) {
                    database.gradeDao().replaceFinalForPeriod(
                        studentId = studentId,
                        periodId = currentPeriod.id,
                        items = finals.data.map { it.toEntity(studentId) },
                    )
                }
                val key = "finals:$studentId:${currentPeriod.id}"
                val error = finals.errorOrNull()
                if (error == null) recordSyncSuccess(key) else recordSyncError(error, key)
                error
            }
        } else {
            null
        }
        val hwError = syncHomework(studentId, monday.minusDays(14), monday.plusDays(21), force = force).error
        val archiveError = syncYearlyFinalGrades(studentId, force = force).errorOrNull()
        val teachersError = syncOperation(DiaryResult.Failure(DiaryError.SessionExpired)) {
            fetchTeachers(studentId, force = force, clearDirectoryCache = false)
        }.errorOrNull()
        val error = listOfNotNull(weekError, gradesError, hwError, periodsError, finalsError, archiveError, teachersError, nextError, prevError)
            .let { errors -> errors.firstOrNull { it is DiaryError.SessionExpired } ?: errors.firstOrNull() }
        if (generation != sessionGeneration) return DiaryError.SessionExpired
        if (error == null) {
            lastBootstrappedStudentId = studentId
            lastBootstrapAtMillis = System.currentTimeMillis()
        }
        return error
    }

    override suspend fun markScheduleChangesRead(studentId: String) {
        val owner = requireOwner(studentId)
        userDatabase.scheduleChangeDao().markAllRead(owner.portalId, owner.studentId)
    }

    override suspend fun toggleHomeworkCompleted(
        homeworkId: String, isCompleted: Boolean, homeworkKind: String, studentId: String?,
    ) {
        val owner = getSession()?.owner(studentId) ?: return
        homeworkRepository.toggleCompleted(owner, homeworkId, isCompleted, homeworkKind)
    }

    override suspend fun setGradeWeightOverride(gradeId: String, weight: Double) =
        setGradeWeightOverrides(setOf(gradeId), weight)

    override suspend fun setGradeWeightOverrides(gradeIds: Set<String>, weight: Double) {
        if (gradeIds.isEmpty()) return
        val owner = requireOwner()
        val dao = userDatabase.gradeWeightDao()
        if (!weight.isFinite() || weight <= 0.0) {
            gradeIds.forEach { id -> dao.delete(owner.portalId, owner.studentId, id) }
            return
        }
        val safeWeight = weight.coerceIn(0.5, 5.0)
        val now = System.currentTimeMillis()
        val grades = database.gradeDao().getGradesByIds(owner.studentId, gradeIds).associateBy { it.id }
        val previous = dao.getAll(owner.portalId, owner.studentId).associateBy { it.gradeId }
        dao.upsertAll(gradeIds.map { id ->
            val grade = grades[id]
            val old = previous[id]
            GradeWeightOverrideEntity(
                gradeId = id,
                weight = safeWeight,
                updatedAtEpochMillis = now,
                portalId = owner.portalId,
                studentId = owner.studentId,
                dateEpochDay = grade?.dateEpochDay ?: old?.dateEpochDay,
                subjectId = grade?.subjectId ?: old?.subjectId,
                subjectName = grade?.subjectName ?: old?.subjectName,
            )
        })
    }

    override suspend fun clearGradeWeightOverrides() {
        val owner = getSession()?.owner(null) ?: return
        userDatabase.gradeWeightDao().deleteAll(owner.portalId, owner.studentId)
    }

    override suspend fun clearSessionExpiredError() {
        database.syncMetaDao().clearSessionExpiredErrors()
    }

    override suspend fun saveLessonNote(lessonId: String, text: String, reminderAtEpochMillis: Long?) =
        notesRepository.saveLessonNote(requireOwner(), lessonId, text, reminderAtEpochMillis)

    override suspend fun saveDayNote(studentId: String, date: LocalDate, text: String) =
        notesRepository.saveDayNote(requireOwner(studentId), date.toEpochDay(), text)

    override suspend fun saveGradeNote(gradeId: String, text: String) =
        notesRepository.saveGradeNote(requireOwner(), gradeId, text)

    override suspend fun getLessonNotesForStudent(studentId: String): Map<String, LessonNoteEntity> {
        val owner = getSession()?.owner(studentId) ?: return emptyMap()
        return userDatabase.lessonNoteDao().getAll(owner.portalId, owner.studentId).associateBy { it.lessonId }
    }

    override suspend fun importLessonNotes(notes: List<LessonNoteEntity>): Int {
        val owner = getSession()?.owner(null) ?: return 0
        val lessonIds = database.lessonDao().getLessonIds(owner.studentId).toSet()
        val owned = notes.filter { it.lessonId in lessonIds }
        return notesRepository.importLessonNotes(owner, owned)
    }

    override suspend fun addPersonalAttachment(
        ownerKind: String,
        ownerId: String,
        localPath: String,
        displayName: String,
    ) = attachmentsRepository.add(requireOwner(), ownerKind, ownerId, localPath, displayName)

    override suspend fun restorePersonalAttachment(entity: PersonalAttachmentEntity) =
        attachmentsRepository.restore(entity)

    override suspend fun getAttachmentsForOwner(ownerKind: String, ownerId: String): List<PersonalAttachmentEntity> =
        getSession()?.owner(null)?.let { attachmentsRepository.getForOwner(it, ownerKind, ownerId) }.orEmpty()

    override suspend fun deletePersonalAttachment(id: String) =
        attachmentsRepository.delete(requireOwner(), id)

    override suspend fun referencedPhotoPaths(): Set<String> =
        userDatabase.personalAttachmentDao().getReferencedPaths().toSet()

    override suspend fun pruneMissingAttachments(): Int =
        getSession()?.owner(null)?.let { attachmentsRepository.pruneMissingFiles(it) } ?: 0

    override suspend fun setBellProfileForDate(date: LocalDate, profileId: String?, studentId: String?) {
        val owner = requireOwner(studentId)
        if (profileId.isNullOrBlank()) {
            userDatabase.bellProfileDateDao().deleteForStudent(owner.portalId, owner.studentId, date.toEpochDay())
        } else {
            userDatabase.bellProfileDateDao().upsert(BellProfileDateEntity(date.toEpochDay(), profileId, owner.portalId, owner.studentId, System.currentTimeMillis()))
        }
    }

    override suspend fun movePersonalHomeworkToDate(homeworkId: String, newDate: LocalDate) =
        homeworkRepository.movePersonalToDate(requireOwner(), homeworkId, newDate)

    override suspend fun buildDiagnosticReport(studentId: String?): String {
        val meta = aggregateSyncMeta(database.syncMetaDao().getAll(), studentId)
        val owner = getSession()?.owner(studentId)
        val overrides = owner?.let { userDatabase.gradeWeightDao().getAll(it.portalId, it.studentId).size } ?: 0
        val notes = owner?.let { userDatabase.lessonNoteDao().getAll(it.portalId, it.studentId).size } ?: 0
        val dayNotes = owner?.let { userDatabase.dayNoteDao().getAll(it.portalId, it.studentId).size } ?: 0
        val gradeNotes = owner?.let { userDatabase.gradeNoteDao().getAll(it.portalId, it.studentId).size } ?: 0
        val prefs = preferencesStore.getPreferences()
        val portal = activePortalDescriptor()
        val periodsCount = studentId?.let { database.periodDao().getPeriods(it).size } ?: 0
        val teachersCount = studentId?.let { database.teacherDao().observeTeachers(it).firstOrNull()?.size } ?: 0
        val gradesCount = studentId?.let { database.gradeDao().observeAllGrades(it).firstOrNull()?.size } ?: 0
        val hwCount = studentId?.let { database.homeworkDao().observeHomeworks(it).firstOrNull()?.size } ?: 0
        val lastOk = meta.lastSuccessEpochMillis?.let { DateFormatting.formatEpochMillisTime(it) } ?: "—"
        return buildString {
            appendLine("Гранит — диагностический отчёт")
            appendLine("Портал: ${portal.shortName} (${portal.id})")
            appendLine("БД кэша / пользователя: v1 / v2 (разделены)")
            appendLine("Расширенный режим: ${if (prefs.advancedModeEnabled) "вкл" else "выкл"}")
            appendLine("Периоды (включая каникулы): $periodsCount")
            appendLine("Оценки: $gradesCount")
            appendLine("ДЗ: $hwCount")
            appendLine("Учителя: $teachersCount")
            appendLine("Коэффициенты по типам работ: ${prefs.workTypeWeights.size}")
            appendLine("Индивидуальные коэффициенты: $overrides")
            appendLine("Заметки к урокам / дням / оценкам: $notes / $dayNotes / $gradeNotes")
            appendLine("Последняя синхронизация: $lastOk")
            appendLine("Последняя ошибка: ${meta.lastErrorType ?: "нет"}")
        }
    }

    override suspend fun exportBackupJson(studentId: String, includePhotos: Boolean): String {
        val session = requireNotNull(getSession())
        require(session.selectedStudentId == studentId)
        return DiaryBackupManager.exportJson(
            database, userDatabase, preferencesStore, studentId, session.resolvedProviderId, includePhotos,
        )
    }

    override suspend fun importBackupJson(
        studentId: String,
        rawJson: String,
        stagedPhotos: Map<String, File>,
        photoDir: File?,
    ): Result<BackupImportResult> {
        val session = getSession()
        if (session?.selectedStudentId != studentId) return Result.failure(IllegalStateException())
        return DiaryBackupManager.importJson(
            userDatabase, preferencesStore, studentId, session.resolvedProviderId, rawJson, stagedPhotos, photoDir,
        )
    }

    override suspend fun loadSearchIndex(studentId: String): DiarySearchIndex =
        DiarySearchEngine.load(database, userDatabase, studentId, requireOwner(studentId).portalId)

    private fun Grade.applyWeights(
        overrides: Map<String, Double>,
        workTypeWeights: Map<String, Double>,
        useDefaultTypeWeights: Boolean,
    ): Grade {
        val resolved = WorkTypeWeights.resolveWeight(
            workType = workType,
            portalWeight = weight,
            workTypeWeights = workTypeWeights,
            gradeOverrideWeight = overrides[id],
            useDefaultTypeWeights = useDefaultTypeWeights,
        )
        return if (kotlin.math.abs(resolved - weight) < 0.0001) this else copy(weight = resolved)
    }

    override suspend fun addPersonalHomework(
        studentId: String,
        subjectId: String,
        subjectName: String,
        date: LocalDate,
        text: String,
        existingId: String?,
        isInProgress: Boolean,
        isHighPriority: Boolean,
        seriesId: String?,
    ) = homeworkRepository.addPersonal(
        requireOwner(studentId), subjectId, subjectName, date, text, existingId, isInProgress, isHighPriority, seriesId,
    )

    override suspend fun addPersonalHomeworkSeries(
        studentId: String, subjectId: String, subjectName: String, dates: List<LocalDate>, text: String,
    ) {
        val owner = requireOwner(studentId)
        val seriesId = if (dates.size > 1) "series-${UUID.randomUUID()}" else null
        userDatabase.withTransaction {
            dates.forEach { date ->
                homeworkRepository.addPersonal(owner, subjectId, subjectName, date, text, seriesId = seriesId)
            }
        }
    }

    override suspend fun updatePersonalHomeworkStatus(
        studentId: String,
        homework: Homework,
        isInProgress: Boolean,
        isHighPriority: Boolean,
    ) = homeworkRepository.updatePersonalStatus(requireOwner(studentId), homework, isInProgress, isHighPriority)

    override suspend fun deletePersonalHomework(homeworkId: String) =
        homeworkRepository.deletePersonal(requireOwner(), homeworkId)

    override suspend fun restorePersonalHomework(snapshot: DeletedHomework) =
        homeworkRepository.restorePersonal(snapshot)

    override suspend fun deletePersonalHomeworkSeries(seriesId: String): DeletedSeries =
        homeworkRepository.deletePersonalSeries(requireOwner(), seriesId)

    private suspend fun isFresh(key: String, ttlMillis: Long): Boolean {
        val meta = database.syncMetaDao().getMeta(key) ?: return false
        val lastOk = meta.lastSuccessEpochMillis ?: return false
        return System.currentTimeMillis() - lastOk in 0 until ttlMillis
    }

    private suspend fun recordSyncSuccess(key: String = GLOBAL_META_KEY) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            val dao = database.syncMetaDao()
            dao.clearSessionExpiredErrors()
            dao.upsert(SyncMetaEntity(key, now, now, null))
        }
    }

    private suspend fun recordSyncError(error: DiaryError, key: String = GLOBAL_META_KEY) {
        database.withTransaction {
            val dao = database.syncMetaDao()
            val previous = dao.getMeta(key)
            dao.upsert(SyncMetaEntity(key, previous?.lastSuccessEpochMillis, System.currentTimeMillis(), encodeError(error)))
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
        const val TTL_YEARLY_FINALS_MS = 12 * 60 * 60_000L
    }
}

private data class LessonPrefsSlice(
    val workTypeWeights: Map<String, Double>,
    val useDefaultTypeWeights: Boolean,
    val customBellsEnabled: Boolean,
    val customBells: List<ru.granit.diary.core.model.entity.BellSlot>,
    val bellProfiles: List<BellProfile>,
    val saturdayProfileId: String?,
)
