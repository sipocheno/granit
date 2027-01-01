package ru.granit.diary.feature.homework

import android.content.Context
import android.widget.Toast
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.DayOfWeek
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.contract.DiaryResult
import ru.granit.diary.core.model.entity.Attachment
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.storage.db.entity.PersonalAttachmentEntity
import ru.granit.diary.data.homeworkKind
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.data.DeletedHomework
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.data.DiarySnapshots
import ru.granit.diary.data.ExportManager
import ru.granit.diary.data.SubjectOption
import ru.granit.diary.ui.components.PreviewableAttachment

enum class HomeworkFilter {
    ACTIVE,
    OVERDUE,
    DONE,
}

data class HomeworkUiState(
    val filter: HomeworkFilter = HomeworkFilter.ACTIVE,
    val overdueCount: Int = 0,
    val selectedDate: LocalDate? = null,
    val dayStripDates: List<LocalDate> = emptyList(),
    val datesWithUndoneHomework: Set<LocalDate> = emptySet(),
    val selectedSubjectId: String? = null,
    val subjects: List<SubjectOption> = emptyList(),
    val groupedByDate: Map<LocalDate, List<Homework>> = emptyMap(),
    val completedPersonalHomeworks: List<Homework> = emptyList(),
    val isRefreshing: Boolean = false,
    val isAddDialogOpen: Boolean = false,
    val downloadingAttachmentId: String? = null,
    val previewAttachment: PreviewableAttachment? = null,
    val syncError: DiaryError? = null,
    val lastSyncEpochMillis: Long? = null,
    val personalAttachments: Map<Pair<String, String>, List<PersonalAttachmentEntity>> = emptyMap(),
    val searchQuery: String = "",
    val deletedHomeworkNotice: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeworkViewModel(
    private val appContext: Context,
    private val repository: DiaryRepository,
    private val preferencesStore: UserPreferencesStore,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val _filter = MutableStateFlow(
        savedStateHandle.get<String>(KEY_FILTER)
            ?.let { runCatching { HomeworkFilter.valueOf(it) }.getOrNull() }
            ?: HomeworkFilter.ACTIVE,
    )
    private val _selectedDate = MutableStateFlow<LocalDate?>(null)
    private val _selectedSubjectId = MutableStateFlow<String?>(savedStateHandle.get(KEY_SUBJECT))
    private val _searchQuery = MutableStateFlow("")
    private val deletionMutex = Mutex()
    private val _deletedNotice = MutableStateFlow<String?>(null)
    private var lastDeletedHomework: DeletedHomework? = null
    private var lastDeletedSingleAttachment: PersonalAttachmentEntity? = null
    private val _isRefreshing = MutableStateFlow(false)
    private val _isAddOpen = MutableStateFlow(false)
    internal val isAddOpen = _isAddOpen.asStateFlow()
    private val _downloadingAttachmentId = MutableStateFlow<String?>(null)
    private val _previewAttachment = MutableStateFlow<PreviewableAttachment?>(null)

    private val studentIdFlow = DiarySnapshots.activeStudentIdFlow(repository)

    private val homeworkFlow = studentIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeAllHomework(id)
    }

    private val subjectsFlow = studentIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeSubjects(id)
    }

    private val homeworkAttachmentsFlow = repository.observeAllPersonalAttachments()
        .map { list -> list.filter { it.ownerKind != "lesson_note" }.groupBy { it.ownerKind to it.ownerId } }

    val uiState: StateFlow<HomeworkUiState> = combine(
        homeworkFlow,
        subjectsFlow,
        combine(_filter, _selectedDate, _selectedSubjectId, ru.granit.diary.data.AppClock.today) { a, b, c, day ->
            (Triple(a, b, c) to day)
        },
        combine(_isRefreshing, _isAddOpen, preferencesStore.preferencesFlow, _downloadingAttachmentId, _previewAttachment) { r, a, p, d, pa ->
            HwFlags(r, a, p, d, pa)
        },
        combine(repository.observeSyncStatus(), homeworkAttachmentsFlow, _searchQuery, _deletedNotice) { s, att, q, del ->
            HwMeta(s, att, q, del)
        },
    ) { allItems, subjects, (filters, today), flags, meta ->
        val (filter, selectedDate, subjectId) = filters
        val syncStatus = meta.syncStatus
        val personalAttachments = meta.personalAttachments
        val q = meta.searchQuery.trim().lowercase()
        val stripDates = buildList {
            var d = today.minusDays(7)
            val end = today.plusDays(14)
            while (!d.isAfter(end)) {
                if (flags.prefs.showSunday || d.dayOfWeek != DayOfWeek.SUNDAY) {
                    add(d)
                }
                d = d.plusDays(1)
            }
        }
        val meaningfulItems = allItems.filter { it.isMeaningful }
        val undoneDates = meaningfulItems.filter { !it.isCompleted }.map { it.date }.toSet()
        val overdueCount = meaningfulItems.count { !it.isCompleted && it.date.isBefore(today) }

        val filtered = meaningfulItems.filter { item ->
            val subjectOk = subjectId == null || item.subjectId == subjectId
            val queryOk = q.isEmpty() || q in item.text.lowercase() || q in item.subjectName.lowercase()
            val dateOk = if (selectedDate != null) {
                item.date == selectedDate
            } else {
                when (filter) {
                    HomeworkFilter.ACTIVE -> !item.isCompleted && !item.date.isBefore(today)
                    HomeworkFilter.OVERDUE -> !item.isCompleted && item.date.isBefore(today)
                    HomeworkFilter.DONE -> item.isCompleted
                }
            }
            subjectOk && queryOk && dateOk
        }

        val grouped = filtered
            .sortedWith(
                compareBy<Homework> { it.date }
                    .thenBy { it.isCompleted }
                    .thenByDescending { it.isHighPriority }
                    .thenBy { it.subjectName },
            )
            .groupBy { it.date }
            .toSortedMap()

        val completedPersonal = meaningfulItems
            .filter { it.isPersonal && it.isCompleted }
            .sortedByDescending { it.date }

        HomeworkUiState(
            filter = filter,
            overdueCount = overdueCount,
            selectedDate = selectedDate,
            dayStripDates = stripDates,
            datesWithUndoneHomework = undoneDates,
            selectedSubjectId = subjectId,
            subjects = subjects,
            groupedByDate = grouped,
            completedPersonalHomeworks = completedPersonal,
            isRefreshing = flags.isRefreshing,
            isAddDialogOpen = flags.isAddOpen,
            downloadingAttachmentId = flags.downloadingAttachmentId,
            previewAttachment = flags.previewAttachment,
            syncError = syncStatus.lastError,
            lastSyncEpochMillis = syncStatus.lastSuccessEpochMillis,
            personalAttachments = personalAttachments,
            searchQuery = meta.searchQuery,
            deletedHomeworkNotice = meta.deletedNotice,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HomeworkUiState(),
        )

    init {
        viewModelScope.launch {
            var previousStudentId: String? = null
            studentIdFlow.collect { studentId ->
                if (previousStudentId != null && previousStudentId != studentId) selectSubject(null)
                previousStudentId = studentId
                if (studentId != null && uiState.value.groupedByDate.isEmpty()) {
                    repository.bootstrapStudent(studentId)
                }
            }
        }
    }

    fun selectFilter(filter: HomeworkFilter) {
        _selectedDate.value = null
        _filter.value = filter
        savedStateHandle[KEY_FILTER] = filter.name
    }

    fun selectDate(date: LocalDate) {
        _selectedDate.value = if (_selectedDate.value == date) null else date
    }

    fun selectSubject(subjectId: String?) {
        _selectedSubjectId.value = subjectId
        savedStateHandle[KEY_SUBJECT] = subjectId
    }

    fun moveToTomorrow(homework: Homework) {
        if (!homework.isPersonal) return
        viewModelScope.launch {
            val next = homework.date.plusDays(1)
            repository.movePersonalHomeworkToDate(homework.id, next)
            Toast.makeText(appContext, "Перенесено на ${DateFormatting.dayMonthShort(next)}", Toast.LENGTH_SHORT).show()
        }
    }

    fun addHomeworkAttachment(ownerKind: String, homeworkId: String, localPath: String, displayName: String) {
        viewModelScope.launch {
            repository.addPersonalAttachment(ownerKind, homeworkId, localPath, displayName)
        }
    }

    fun deleteHomeworkAttachment(attachmentId: String, localPath: String? = null) {
        viewModelScope.launch {
            deletionMutex.withLock {
                flushPendingDeletions()
                val entity = uiState.value.personalAttachments.values.flatten()
                    .firstOrNull { it.id == attachmentId }
                lastDeletedSingleAttachment = entity
                lastDeletedHomework = null
                repository.deletePersonalAttachment(attachmentId)
                _deletedNotice.value = "Фото удалено"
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

    fun toggleCompleted(homework: Homework, completed: Boolean) {
        viewModelScope.launch {
            repository.toggleHomeworkCompleted(homework.id, completed, homework.homeworkKind)
        }
    }

    fun togglePersonalInProgress(homework: Homework) {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            repository.updatePersonalHomeworkStatus(
                studentId = studentId,
                homework = homework,
                isInProgress = !homework.isInProgress,
                isHighPriority = homework.isHighPriority,
            )
        }
    }

    fun togglePersonalHighPriority(homework: Homework) {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            repository.updatePersonalHomeworkStatus(
                studentId = studentId,
                homework = homework,
                isInProgress = homework.isInProgress,
                isHighPriority = !homework.isHighPriority,
            )
        }
    }

    fun copyPersonalHomeworkToTomorrow(homework: Homework) {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            val prefs = preferencesStore.getPreferences()
            val today = ru.granit.diary.data.AppClock.today.value
            val targetDate = DateFormatting.nextSchoolDay(today, if (prefs.showSunday) 7 else prefs.weekDays)
            val existing = repository.getHomeworksForDate(studentId, targetDate)
            val normalizedText = homework.text.trim()
            val isDuplicate = existing.any {
                it.isPersonal &&
                    it.subjectId == homework.subjectId &&
                    it.text.trim().equals(normalizedText, ignoreCase = true)
            }
            if (isDuplicate) {
                Toast.makeText(
                    appContext,
                    "Уже добавлено на ${DateFormatting.dayMonthShort(targetDate)}",
                    Toast.LENGTH_SHORT,
                ).show()
                return@launch
            }
            repository.addPersonalHomework(
                studentId = studentId,
                subjectId = homework.subjectId,
                subjectName = homework.subjectName,
                date = targetDate,
                text = normalizedText,
                isInProgress = false,
                isHighPriority = homework.isHighPriority,
            )
            Toast.makeText(appContext, "Скопировано на ${DateFormatting.dayMonthShort(targetDate)}", Toast.LENGTH_SHORT).show()
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun deletePersonalHomework(homework: Homework) {
        viewModelScope.launch {
            deletionMutex.withLock {
                flushPendingDeletions()
                lastDeletedHomework = repository.deletePersonalHomework(homework.id) ?: return@withLock
                _deletedNotice.value = "Удалено: ${homework.subjectName}"
            }
        }
    }

    fun deletePersonalHomeworkSeries(seriesId: String, subjectName: String) {
        viewModelScope.launch {
            deletionMutex.withLock {
                flushPendingDeletions()
                val removed = repository.deletePersonalHomeworkSeries(seriesId)
                withContext(Dispatchers.IO) {
                    removed.paths.forEach { ru.granit.diary.data.LocalPhotoStore.deleteFile(it) }
                }
                Toast.makeText(appContext, "Удалена серия (${removed.count}): $subjectName", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun finishDeletion(undo: Boolean) {
        val scope = (appContext.applicationContext as ru.granit.diary.GranitApp).appScope
        scope.launch(Dispatchers.Main.immediate) {
            deletionMutex.withLock {
                _deletedNotice.value = null
                if (!undo) {
                    flushPendingDeletions()
                    return@withLock
                }
                try {
                    lastDeletedSingleAttachment?.let { repository.restorePersonalAttachment(it) }
                    lastDeletedHomework?.let { repository.restorePersonalHomework(it) }
                    lastDeletedSingleAttachment = null
                    lastDeletedHomework = null
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _deletedNotice.value = appContext.getString(ru.granit.diary.R.string.homework_restore_failed)
                }
            }
        }
    }

    private suspend fun flushPendingDeletions() {
        val filesToRemove = buildList {
            lastDeletedHomework?.attachments?.forEach { add(it.localPath) }
            lastDeletedSingleAttachment?.let { add(it.localPath) }
        }
        lastDeletedHomework = null
        lastDeletedSingleAttachment = null
        if (filesToRemove.isNotEmpty()) {
            val referenced = repository.referencedPhotoPaths()
            withContext(Dispatchers.IO) {
                filesToRemove.filterNot { it in referenced }.forEach { ru.granit.diary.data.LocalPhotoStore.deleteFile(it) }
            }
        }
    }

    override fun onCleared() {
        (appContext.applicationContext as ru.granit.diary.GranitApp).appScope.launch(Dispatchers.Main.immediate) {
            deletionMutex.withLock { flushPendingDeletions() }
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

    fun openAddDialog() {
        _isAddOpen.value = true
    }

    fun closeAddDialog() {
        _isAddOpen.value = false
    }

    fun addPersonalHomework(
        subject: SubjectOption,
        date: LocalDate,
        text: String,
        repeatMode: HomeworkRepeatMode = HomeworkRepeatMode.NONE,
    ) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            val dates = when (repeatMode) {
                HomeworkRepeatMode.NONE -> listOf(date)
                HomeworkRepeatMode.WEEKLY -> (0..3).map { date.plusWeeks(it.toLong()) }
                HomeworkRepeatMode.MON_WED_FRI -> (0..27).map { date.plusDays(it.toLong()) }
                    .filter { it.dayOfWeek in setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY) }
                HomeworkRepeatMode.TUE_THU -> (0..27).map { date.plusDays(it.toLong()) }
                    .filter { it.dayOfWeek in setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY) }
            }
            repository.addPersonalHomeworkSeries(studentId, subject.id, subject.name, dates, text)
            _isAddOpen.value = false
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            val today = ru.granit.diary.data.AppClock.today.value
            _isRefreshing.value = true
            try {
                repository.syncHomework(studentId, today.minusDays(7), today.plusDays(14), force = true)
            } finally {
                _isRefreshing.value = false
            }
        }
    }
}

private data class HwFlags(
    val isRefreshing: Boolean,
    val isAddOpen: Boolean,
    val prefs: ru.granit.diary.core.storage.prefs.UserPreferences,
    val downloadingAttachmentId: String?,
    val previewAttachment: PreviewableAttachment?,
)

private data class HwMeta(
    val syncStatus: ru.granit.diary.data.SyncStatus,
    val personalAttachments: Map<Pair<String, String>, List<PersonalAttachmentEntity>>,
    val searchQuery: String,
    val deletedNotice: String?,
)

private const val KEY_FILTER = "hw_filter"
private const val KEY_SUBJECT = "hw_subject"
