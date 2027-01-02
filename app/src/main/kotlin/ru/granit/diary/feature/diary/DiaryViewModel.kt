package ru.granit.diary.feature.diary

import android.content.Context
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import ru.granit.diary.core.model.calculator.ImportantWorkDetector
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.contract.DiaryResult
import ru.granit.diary.core.model.entity.Attachment
import ru.granit.diary.core.model.entity.BellPresets
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.Student
import ru.granit.diary.core.storage.db.entity.LessonNoteEntity
import ru.granit.diary.core.storage.db.entity.PersonalAttachmentEntity
import ru.granit.diary.core.storage.db.entity.ScheduleChangeEntity
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.AppClock
import ru.granit.diary.data.AppUpdateInfo
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.data.DiarySearchHit
import ru.granit.diary.data.DiarySnapshots
import ru.granit.diary.data.ExportManager
import ru.granit.diary.data.UpdateManager
import ru.granit.diary.sync.LessonAlarmScheduler
import ru.granit.diary.sync.LessonNoteReminderScheduler
import ru.granit.diary.sync.SilentEsiaRefresher
import ru.granit.diary.ui.components.PreviewableAttachment

data class DayIndicator(
    val hasGrades: Boolean = false,
    val hasUndoneHomework: Boolean = false,
)

data class DiaryUiState(
    val selectedDate: LocalDate = AppClock.today.value,
    val today: LocalDate = AppClock.today.value,
    val weekDays: Int = 5,
    val showSunday: Boolean = false,
    val autoSwitchMinutes: Int = 17 * 60,
    val lessonsByDate: Map<LocalDate, List<Lesson>> = emptyMap(),
    val indicators: Map<LocalDate, DayIndicator> = emptyMap(),
    val isRefreshing: Boolean = false,
    val selectedLesson: Lesson? = null,
    val syncError: DiaryError? = null,
    val lastSyncEpochMillis: Long? = null,
    val showTomorrowSuggestion: Boolean = false,
    val currentPeriodId: String? = null,
    val lessonNotes: Map<String, String> = emptyMap(),
    val dayNotes: Map<Long, String> = emptyMap(),
    val lessonNoteReminders: Map<String, Long?> = emptyMap(),
    val downloadingAttachmentId: String? = null,
    val previewAttachment: PreviewableAttachment? = null,
    val scheduleHint: String? = null,
    val vacations: List<Period> = emptyList(),
    val students: List<Student> = emptyList(),
    val activeStudentId: String? = null,
    val nextSchoolDayDate: LocalDate? = null,
    val scheduleChanges: List<ScheduleChangeEntity> = emptyList(),
    val unreadChangesCount: Int = 0,
    val personalAttachments: Map<String, List<PersonalAttachmentEntity>> = emptyMap(),
    val availableUpdate: AppUpdateInfo? = null,
    val updateDownloadProgress: Int? = null,
    val updateStatusMessage: String? = null,
    val undoNotice: String? = null,
    val sessionExpiredHint: String? = null,
    val upcomingImportantWorks: List<ImportantWorkItem> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class DiaryViewModel(
    private val appContext: Context,
    private val repository: DiaryRepository,
    private val preferencesStore: UserPreferencesStore,
    private val silentEsiaRefresher: SilentEsiaRefresher,
    private val updateManager: UpdateManager,
    private val savedStateHandle: androidx.lifecycle.SavedStateHandle,
) : ViewModel() {

    private val _selectedDate = MutableStateFlow(savedStateHandle.get<Long>("diaryDate")?.let(LocalDate::ofEpochDay) ?: AppClock.today.value)
    private val _isRefreshing = MutableStateFlow(false)
    private val _selectedLessonId = MutableStateFlow<String?>(null)
    private val _downloadingAttachmentId = MutableStateFlow<String?>(null)
    private val _previewAttachment = MutableStateFlow<PreviewableAttachment?>(null)
    private val _isSearchOpen = MutableStateFlow(false)
    private val _searchQuery = MutableStateFlow("")
    private val searchAttempt = MutableStateFlow(0)
    private val _undoNotice = MutableStateFlow<String?>(null)
    private var lastDeletedNote: Triple<String, String, Long?>? = null
    private var lastDeletedAttachment: PersonalAttachmentEntity? = null
    private val _sessionExpiredHint = MutableStateFlow<String?>(null)
    private val _importantWorks = MutableStateFlow<List<ImportantWorkItem>>(emptyList())

    init {
        viewModelScope.launch {
            repository.sessionFlow.collect {
                _sessionExpiredHint.value = repository.activePortalDescriptor().sessionExpiredHint
            }
        }
    }

    fun loadUpcomingImportantWorks() {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            val today = AppClock.today.value
            val lessons = repository.getLessonsInRange(studentId, today, today.plusDays(30))
            val notes = uiState.value.lessonNotes
            val reminders = uiState.value.lessonNoteReminders
            _importantWorks.value = lessons
                .filter { !it.isCancelled }
                .sortedWith(compareBy<Lesson> { it.date }.thenBy { it.number })
                .mapNotNull { lesson ->
                    val label = ImportantWorkDetector.detectForLesson(lesson, notes[lesson.id]) ?: return@mapNotNull null
                    ImportantWorkItem(
                        lesson = lesson,
                        label = label,
                        hasReminder = reminders[lesson.id]?.let { it > System.currentTimeMillis() } == true,
                    )
                }
        }
    }

    fun scheduleDayBeforeReminder(item: ImportantWorkItem) {
        val targetDate = item.lesson.date.minusDays(1)
        val triggerMillis = targetDate
            .atTime(18, 0)
            .atZone(java.time.ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        if (triggerMillis <= System.currentTimeMillis()) {
            Toast.makeText(appContext, "Напоминание можно поставить только за день до работы", Toast.LENGTH_SHORT).show()
            return
        }
        val existingNote = uiState.value.lessonNotes[item.lesson.id].orEmpty()
        val noteText = existingNote.ifBlank { "${item.label}: ${item.lesson.subjectName}" }
        saveLessonNote(item.lesson.id, noteText, triggerMillis)
    }

    private val activeStudentIdFlow = DiarySnapshots.activeStudentIdFlow(repository)
    val searchState: StateFlow<DiarySearchState> = combine(activeStudentIdFlow, _isSearchOpen, searchAttempt) { studentId, open, _ ->
        DiarySearchState(studentId, open, _searchQuery.value)
    }.transformLatest { search ->
        emit(search)
        val studentId = search.studentId ?: return@transformLatest
        if (!search.isOpen) return@transformLatest

        val index = try {
            repository.loadSearchIndex(studentId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _searchQuery.collect { query ->
                emit(search.copy(query = query, isSearching = false, failed = true))
            }
            return@transformLatest
        }
        _searchQuery.collectLatest { query ->
            if (query.length < 2) {
                emit(search.copy(query = query, isSearching = false))
                return@collectLatest
            }
            delay(200)
            emit(search.copy(query = query, results = index.search(query), isSearching = false))
        }
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(),
        initialValue = DiarySearchState(null, false, ""),
    )

    private val activeWeekMondayFlow = _selectedDate
        .map { DateFormatting.mondayOf(it) }
        .distinctUntilChanged()

    private val loadedRangeFlow = combine(activeStudentIdFlow, activeWeekMondayFlow) { studentId, monday ->
        Triple(studentId, monday.minusWeeks(1), monday.plusWeeks(1).plusDays(6))
    }.flatMapLatest { (studentId, from, to) ->
        if (studentId == null) flowOf(emptyList())
        else repository.observeLessonsInRange(studentId, from, to)
    }

    private val lessonGroups = loadedRangeFlow.map { lessons ->
        val grouped = lessons.groupBy { it.date }
        val indicators = grouped.mapValues { (_, dayLessons) ->
            DayIndicator(
                hasGrades = dayLessons.any { it.grades.isNotEmpty() },
                hasUndoneHomework = dayLessons.any {
                    val hw = it.homework
                    hw != null && hw.isMeaningful && !hw.isCompleted
                },
            )
        }
        Triple(grouped, indicators, lessons.associateBy { it.id })
    }.flowOn(Dispatchers.Default)

    private val currentPeriodIdFlow = activeStudentIdFlow.flatMapLatest { studentId ->
        if (studentId == null) flowOf(null)
        else repository.observeAcademicPeriods(studentId).map { periods ->
            periods.firstOrNull { it.isCurrent }?.id ?: periods.firstOrNull()?.id
        }
    }

    private val vacationsFlow = activeStudentIdFlow.flatMapLatest { studentId ->
        if (studentId == null) flowOf(emptyList())
        else repository.observeVacations(studentId)
    }

    private val unreadChangesFlow = activeStudentIdFlow.flatMapLatest { studentId ->
        if (studentId == null) flowOf(0) else repository.observeUnreadChangesCount(studentId)
    }
    private val scheduleChangesFlow = activeStudentIdFlow.flatMapLatest { studentId ->
        if (studentId == null) flowOf(emptyList())
        else repository.observeScheduleChanges(studentId)
    }

    private val personalAttachmentsFlow = repository.observeAllPersonalAttachments()
        .map { list -> list.filter { it.ownerKind == "lesson_note" }.groupBy { it.ownerId } }

    private val dayNotesFlow = activeStudentIdFlow.flatMapLatest { studentId ->
        if (studentId == null) flowOf(emptyMap())
        else repository.observeDayNotes(studentId)
    }

    val uiState: StateFlow<DiaryUiState> = combine(
        combine(_selectedDate, AppClock.today, AppClock.nowTime, unreadChangesFlow) { selected, today, time, unread ->
            Triple(selected, today, time) to unread
        },
        preferencesStore.preferencesFlow,
        lessonGroups,
        combine(
            repository.observeSyncStatus(),
            combine(repository.observeLessonNoteEntities(), dayNotesFlow) { n, dn -> n to dn },
            repository.observeStudents(),
            combine(vacationsFlow, scheduleChangesFlow, personalAttachmentsFlow) { v, sc, pa ->
                Triple(v, sc, pa)
            },
            combine(
                _previewAttachment,
                combine(updateManager.state, _undoNotice, _sessionExpiredHint, _importantWorks) { u, un, h, iw ->
                    ExtraSignals(u, un, h, iw)
                },
            ) { pa, extra ->
                DiaryExtraUi(
                    previewAttachment = pa,
                    availableUpdate = if (extra.update.showBanner) extra.update.availableUpdate else null,
                    updateDownloadProgress = extra.update.downloadProgress,
                    updateStatusMessage = extra.update.statusMessage,
                    undoNotice = extra.undoNotice,
                    sessionExpiredHint = extra.sessionExpiredHint,
                    upcomingImportantWorks = extra.importantWorks,
                )
            },
        ) { sync, (notes, dayNotes), students, (vacations, changes, attachments), extra ->
            DiaryMetaBundle(sync, notes, dayNotes, students, vacations, changes, attachments, extra)
        },
        combine(
            _isRefreshing,
            _selectedLessonId,
            currentPeriodIdFlow,
            activeStudentIdFlow,
            _downloadingAttachmentId,
        ) { r, sel, pid, sid, dl ->
            DiaryControls(r, sel, pid, sid, dl)
        },
    ) { (dates, unread), prefs, (grouped, indicators, byId), meta, ctrl ->
        val (selectedDate, today, nowTime) = dates
        val todayLessons = grouped[today].orEmpty().filter { !it.isCancelled }
        val lastLessonEnd = todayLessons.mapNotNull { it.endTime }.maxOrNull()
        val afterLessons = (lastLessonEnd != null && nowTime.isAfter(lastLessonEnd)) ||
            (nowTime.hour * 60 + nowTime.minute >= prefs.autoSwitchTomorrowMinutes)

        val currentMonday = DateFormatting.mondayOf(selectedDate)
        val saturday = currentMonday.plusDays(5)
        val hasSaturdayLessons = grouped[saturday].orEmpty().isNotEmpty()
        val effectiveWeekDays = when {
            prefs.showSunday -> 7
            prefs.weekDays == 6 || hasSaturdayLessons || selectedDate == saturday -> 6
            else -> 5
        }
        val nextWithLessons = grouped.keys
            .filter { it.isAfter(selectedDate) && grouped[it].orEmpty().any { l -> !l.isCancelled } }
            .minOrNull()
            ?: DateFormatting.nextSchoolDay(selectedDate, effectiveWeekDays)

        DiaryUiState(
            selectedDate = selectedDate,
            today = today,
            weekDays = effectiveWeekDays,
            showSunday = prefs.showSunday,
            autoSwitchMinutes = prefs.autoSwitchTomorrowMinutes,
            lessonsByDate = grouped,
            indicators = indicators,
            isRefreshing = ctrl.isRefreshing,
            selectedLesson = ctrl.selectedLessonId?.let { byId[it] },
            syncError = meta.syncStatus.lastError,
            lastSyncEpochMillis = meta.syncStatus.lastSuccessEpochMillis,
            showTomorrowSuggestion = selectedDate == today && afterLessons,
            currentPeriodId = ctrl.currentPeriodId,
            lessonNotes = meta.notes.mapValues { it.value.text },
            dayNotes = meta.dayNotes,
            lessonNoteReminders = meta.notes.mapValues { it.value.reminderAtEpochMillis },
            downloadingAttachmentId = ctrl.downloadingAttachmentId,
            previewAttachment = meta.extra.previewAttachment,
            scheduleHint = BellPresets.detectScheduleHint(grouped[selectedDate].orEmpty()),
            vacations = meta.vacations,
            students = meta.students,
            activeStudentId = ctrl.activeStudentId,
            nextSchoolDayDate = nextWithLessons,
            scheduleChanges = meta.changes,
            unreadChangesCount = unread,
            personalAttachments = meta.noteAttachments,
            availableUpdate = meta.extra.availableUpdate,
            updateDownloadProgress = meta.extra.updateDownloadProgress,
            updateStatusMessage = meta.extra.updateStatusMessage,
            undoNotice = meta.extra.undoNotice,
            sessionExpiredHint = meta.extra.sessionExpiredHint,
            upcomingImportantWorks = meta.extra.upcomingImportantWorks,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DiaryUiState(),
        )

    init {
        viewModelScope.launch {
            activeStudentIdFlow.collect { studentId ->
                if (studentId != null) {
                    val err = repository.bootstrapStudent(studentId)
                    if (err is DiaryError.SessionExpired && silentEsiaRefresher.tryRefresh()) {
                        repository.clearSessionExpiredError()
                        repository.bootstrapStudent(studentId, force = true)
                    }
                    LessonAlarmScheduler.scheduleNext(appContext)
                }
            }
        }
        viewModelScope.launch {
            val session = repository.getSession()
            updateManager.checkSilentlyIfDue(isDemoMode = session?.isDemoMode == true)
        }
    }

    fun dismissUpdate() = updateManager.dismissBanner()

    fun skipUpdate() = updateManager.skipCurrentVersion()

    fun downloadAndInstallUpdate() = updateManager.downloadAndInstall()

    fun cancelUpdateDownload() = updateManager.cancelDownload()

    fun consumeUpdateStatusMessage() = updateManager.consumeStatusMessage()

    fun selectDate(date: LocalDate) {
        val prevMonday = DateFormatting.mondayOf(_selectedDate.value)
        val newMonday = DateFormatting.mondayOf(date)
        _selectedDate.value = date
        savedStateHandle["diaryDate"] = date.toEpochDay()
        if (prevMonday != newMonday) {
            viewModelScope.launch {
                val studentId = repository.getSession()?.selectedStudentId ?: return@launch
                refreshWeek(studentId, date, showIndicator = false, force = false)
            }
        }
    }

    fun jumpToToday() {
        selectDate(AppClock.today.value)
    }

    fun jumpToNextSchoolDay() {
        val next = uiState.value.nextSchoolDayDate
            ?: DateFormatting.nextSchoolDay(_selectedDate.value, uiState.value.weekDays)
        selectDate(next)
    }

    fun saveLessonNote(lessonId: String, text: String, reminderAtEpochMillis: Long?) {
        viewModelScope.launch {
            val prevText = uiState.value.lessonNotes[lessonId].orEmpty()
            val prevReminder = uiState.value.lessonNoteReminders[lessonId]
            val trimmed = text.trim()
            if (trimmed.isEmpty() && reminderAtEpochMillis == null && prevText.isNotBlank()) {
                flushPendingAttachmentDelete()
                lastDeletedNote = Triple(lessonId, prevText, prevReminder)
                _undoNotice.value = "Заметка удалена"
            }
            repository.saveLessonNote(lessonId, text, reminderAtEpochMillis)
            val hasReminder = reminderAtEpochMillis != null && reminderAtEpochMillis > System.currentTimeMillis()
            _importantWorks.value = _importantWorks.value.map { item ->
                if (item.lesson.id == lessonId) item.copy(hasReminder = hasReminder) else item
            }
            if (hasReminder) {
                LessonNoteReminderScheduler.schedule(
                    context = appContext,
                    lessonId = lessonId,
                    text = trimmed.ifBlank { "Заметка к уроку" },
                    triggerAtMillis = reminderAtEpochMillis,
                )
                Toast.makeText(appContext, "Напоминание установлено", Toast.LENGTH_SHORT).show()
            } else {
                LessonNoteReminderScheduler.cancel(appContext, lessonId)
            }
        }
    }

    fun downloadAndOpenAttachment(attachment: Attachment) {
        if (_downloadingAttachmentId.value != null) return
        viewModelScope.launch {
            _downloadingAttachmentId.value = attachment.id
            try {
                when (val res = repository.downloadAttachment(attachment.url, attachment.title)) {
                    is DiaryResult.Success -> {
                        val (file, uri, mime) = kotlinx.coroutines.withContext(Dispatchers.IO) {
                            ExportManager.saveAttachmentToFile(appContext, res.data)
                        }
                        val preview = PreviewableAttachment(res.data.fileName, file, uri, mime)
                        if (preview.isPdf || preview.isImage) {
                            _previewAttachment.value = preview
                        } else if (!ExportManager.openUri(appContext, uri, mime)) {
                            Toast.makeText(appContext, "Не найдено приложение для открытия файла", Toast.LENGTH_SHORT).show()
                        }
                    }
                    is DiaryResult.Failure -> {
                        val msg = when (val e = res.error) {
                            DiaryError.SessionExpired -> "Сессия истекла — войдите заново"
                            DiaryError.NetworkUnavailable -> "Нет подключения к сети"
                            is DiaryError.Unknown -> e.message ?: "Не удалось скачать файл"
                            else -> "Не удалось скачать файл"
                        }
                        Toast.makeText(appContext, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(appContext, "Не удалось сохранить вложение", Toast.LENGTH_SHORT).show()
            } finally {
                _downloadingAttachmentId.value = null
            }
        }
    }

    fun dismissAttachmentPreview() {
        _previewAttachment.value = null
    }

    fun retrySearch() { searchAttempt.value++ }

    fun openSearch() {
        _isSearchOpen.value = true
    }

    fun closeSearch() {
        _isSearchOpen.value = false
        _searchQuery.value = ""
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun refreshOnResume() {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            repository.bootstrapStudent(studentId, force = false)
        }
    }

    fun selectStudent(studentId: String) {
        closeSearch()
        viewModelScope.launch {
            repository.selectStudent(studentId)
            ru.granit.diary.widget.WidgetUpdater.refreshAll(appContext)
            repository.bootstrapStudent(studentId, force = true)
            LessonAlarmScheduler.scheduleNext(appContext)
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            refreshWeek(studentId, _selectedDate.value, showIndicator = true, force = true)
            LessonAlarmScheduler.scheduleNext(appContext)
        }
    }

    fun markScheduleChangesRead() {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            repository.markScheduleChangesRead(studentId)
        }
    }

    fun openLessonFromSearch(hit: DiarySearchHit) {
        closeSearch()
        val targetDate = hit.date ?: return
        selectDate(targetDate)
        val lessonId = hit.lessonId
        if (!lessonId.isNullOrBlank()) {
            _selectedLessonId.value = lessonId
        }
    }

    fun addNoteAttachment(lessonId: String, localPath: String, displayName: String) {
        viewModelScope.launch {
            repository.addPersonalAttachment("lesson_note", lessonId, localPath, displayName)
        }
    }

    fun deleteNoteAttachment(id: String, localPath: String? = null) {
        viewModelScope.launch {
            flushPendingAttachmentDelete()
            val entity = uiState.value.personalAttachments.values.flatten().firstOrNull { it.id == id }
            lastDeletedAttachment = entity
            lastDeletedNote = null
            repository.deletePersonalAttachment(id)
            _undoNotice.value = "Фото заметки удалено"
        }
    }

    fun undoDelete() {
        val attachment = lastDeletedAttachment
        if (attachment != null) {
            lastDeletedAttachment = null
            _undoNotice.value = null
            viewModelScope.launch { repository.restorePersonalAttachment(attachment) }
            return
        }
        val note = lastDeletedNote ?: return
        lastDeletedNote = null
        _undoNotice.value = null
        viewModelScope.launch {
            repository.saveLessonNote(note.first, note.second, note.third)
            if (note.third != null && note.third!! > System.currentTimeMillis()) {
                LessonNoteReminderScheduler.schedule(
                    context = appContext,
                    lessonId = note.first,
                    text = note.second.ifBlank { "Заметка к уроку" },
                    triggerAtMillis = note.third!!,
                )
            }
        }
    }

    fun consumeUndoNotice() {
        _undoNotice.value = null
        viewModelScope.launch { flushPendingAttachmentDelete() }
    }

    private suspend fun flushPendingAttachmentDelete() {
        val path = lastDeletedAttachment?.localPath
        lastDeletedAttachment = null
        if (!path.isNullOrBlank()) {
            val referenced = repository.referencedPhotoPaths()
            if (path !in referenced) {
                withContext(Dispatchers.IO) {
                    ru.granit.diary.data.LocalPhotoStore.deleteFile(path)
                }
            }
        }
    }

    override fun onCleared() {
        val path = lastDeletedAttachment?.localPath ?: return
        lastDeletedAttachment = null
        (appContext.applicationContext as ru.granit.diary.GranitApp).appScope.launch(Dispatchers.IO) {
            if (path !in repository.referencedPhotoPaths()) {
                ru.granit.diary.data.LocalPhotoStore.deleteFile(path)
            }
        }
    }

    fun openPersonalAttachment(entity: PersonalAttachmentEntity) {
        val preview = ru.granit.diary.data.LocalPhotoStore.toPreviewable(appContext, entity)
        if (preview != null) {
            _previewAttachment.value = preview
        } else {
            Toast.makeText(appContext, "Файл не найден", Toast.LENGTH_SHORT).show()
        }
    }

    fun saveDayNote(date: LocalDate, text: String) {
        val studentId = uiState.value.activeStudentId ?: return
        viewModelScope.launch {
            repository.saveDayNote(studentId, date, text)
        }
    }

    fun openLessonDetails(lesson: Lesson) {
        _selectedLessonId.value = lesson.id
    }

    fun closeLessonDetails() {
        _selectedLessonId.value = null
    }

    fun toggleHomework(homeworkId: String, completed: Boolean) {
        viewModelScope.launch {
            repository.toggleHomeworkCompleted(homeworkId, completed)
        }
    }

    private suspend fun refreshWeek(studentId: String, date: LocalDate, showIndicator: Boolean, force: Boolean) {
        if (showIndicator) _isRefreshing.value = true
        val monday = DateFormatting.mondayOf(date)
        try {
            val result = repository.syncWeek(studentId, monday, force = force)
            if (result.error is DiaryError.SessionExpired && silentEsiaRefresher.tryRefresh()) {
                repository.clearSessionExpiredError()
                repository.syncWeek(studentId, monday, force = true)
            }
        } finally {
            if (showIndicator) _isRefreshing.value = false
        }
    }
}

data class DiarySearchState(
    val studentId: String?,
    val isOpen: Boolean,
    val query: String,
    val isSearching: Boolean = isOpen,
    val failed: Boolean = false,
    val results: List<DiarySearchHit> = emptyList(),
)

private data class DiaryExtraUi(
    val previewAttachment: PreviewableAttachment?,
    val availableUpdate: AppUpdateInfo?,
    val updateDownloadProgress: Int?,
    val updateStatusMessage: String?,
    val undoNotice: String?,
    val sessionExpiredHint: String?,
    val upcomingImportantWorks: List<ImportantWorkItem>,
)

private data class ExtraSignals(
    val update: ru.granit.diary.data.UpdateState,
    val undoNotice: String?,
    val sessionExpiredHint: String?,
    val importantWorks: List<ImportantWorkItem>,
)

private data class DiaryMetaBundle(
    val syncStatus: ru.granit.diary.data.SyncStatus,
    val notes: Map<String, LessonNoteEntity>,
    val dayNotes: Map<Long, String>,
    val students: List<Student>,
    val vacations: List<Period>,
    val changes: List<ScheduleChangeEntity>,
    val noteAttachments: Map<String, List<PersonalAttachmentEntity>>,
    val extra: DiaryExtraUi,
)

private data class DiaryControls(
    val isRefreshing: Boolean,
    val selectedLessonId: String?,
    val currentPeriodId: String?,
    val activeStudentId: String?,
    val downloadingAttachmentId: String?,
)
