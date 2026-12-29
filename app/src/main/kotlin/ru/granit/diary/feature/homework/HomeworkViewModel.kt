package ru.granit.diary.feature.homework

import android.content.Context
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.DayOfWeek
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.contract.DiaryResult
import ru.granit.diary.core.model.entity.Attachment
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.data.DiarySnapshots
import ru.granit.diary.data.ExportManager
import ru.granit.diary.data.SubjectOption
import ru.granit.diary.provider.spb.api.SpbFileDownloader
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
    val isRefreshing: Boolean = false,
    val isAddDialogOpen: Boolean = false,
    val downloadingAttachmentId: String? = null,
    val previewAttachment: PreviewableAttachment? = null,
    val syncError: DiaryError? = null,
    val lastSyncEpochMillis: Long? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeworkViewModel(
    private val appContext: Context,
    private val repository: DiaryRepository,
    preferencesStore: UserPreferencesStore,
    private val fileDownloader: SpbFileDownloader,
) : ViewModel() {

    private val _filter = MutableStateFlow(HomeworkFilter.ACTIVE)
    private val _selectedDate = MutableStateFlow<LocalDate?>(null)
    private val _selectedSubjectId = MutableStateFlow<String?>(null)
    private val _isRefreshing = MutableStateFlow(false)
    private val _isAddOpen = MutableStateFlow(false)
    private val _downloadingAttachmentId = MutableStateFlow<String?>(null)
    private val _previewAttachment = MutableStateFlow<PreviewableAttachment?>(null)

    private val studentIdFlow = DiarySnapshots.activeStudentIdFlow(repository)

    private val homeworkFlow = studentIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeAllHomework(id)
    }

    private val subjectsFlow = studentIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeSubjects(id)
    }

    val uiState: StateFlow<HomeworkUiState> = combine(
        homeworkFlow,
        subjectsFlow,
        combine(_filter, _selectedDate, _selectedSubjectId) { a, b, c -> Triple(a, b, c) },
        combine(_isRefreshing, _isAddOpen, preferencesStore.preferencesFlow, _downloadingAttachmentId, _previewAttachment) { r, a, p, d, pa ->
            HwFlags(r, a, p, d, pa)
        },
        repository.observeSyncStatus(),
    ) { allItems, subjects, (filter, selectedDate, subjectId), flags, syncStatus ->
        val today = LocalDate.now()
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
            val dateOk = if (selectedDate != null) {
                item.date == selectedDate
            } else {
                when (filter) {
                    HomeworkFilter.ACTIVE -> !item.isCompleted && !item.date.isBefore(today)
                    HomeworkFilter.OVERDUE -> !item.isCompleted && item.date.isBefore(today)
                    HomeworkFilter.DONE -> item.isCompleted
                }
            }
            subjectOk && dateOk
        }

        val grouped = filtered
            .sortedWith(compareBy<Homework> { it.date }.thenBy { it.isCompleted }.thenBy { it.subjectName })
            .groupBy { it.date }
            .toSortedMap()

        HomeworkUiState(
            filter = filter,
            overdueCount = overdueCount,
            selectedDate = selectedDate,
            dayStripDates = stripDates,
            datesWithUndoneHomework = undoneDates,
            selectedSubjectId = subjectId,
            subjects = subjects,
            groupedByDate = grouped,
            isRefreshing = flags.isRefreshing,
            isAddDialogOpen = flags.isAddOpen,
            downloadingAttachmentId = flags.downloadingAttachmentId,
            previewAttachment = flags.previewAttachment,
            syncError = syncStatus.lastError,
            lastSyncEpochMillis = syncStatus.lastSuccessEpochMillis,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeworkUiState(),
    )

    init {
        viewModelScope.launch {
            studentIdFlow.collect { studentId ->
                if (studentId != null && uiState.value.groupedByDate.isEmpty()) {
                    repository.bootstrapStudent(studentId)
                }
            }
        }
    }

    fun selectFilter(filter: HomeworkFilter) {
        _selectedDate.value = null
        _filter.value = filter
    }

    fun selectDate(date: LocalDate) {
        _selectedDate.value = if (_selectedDate.value == date) null else date
    }

    fun selectSubject(subjectId: String?) {
        _selectedSubjectId.value = subjectId
    }

    fun toggleCompleted(homeworkId: String, completed: Boolean) {
        viewModelScope.launch {
            repository.toggleHomeworkCompleted(homeworkId, completed)
        }
    }

    fun deletePersonalHomework(homeworkId: String) {
        viewModelScope.launch {
            repository.deletePersonalHomework(homeworkId)
        }
    }

    fun downloadAndOpenAttachment(attachment: Attachment) {
        if (_downloadingAttachmentId.value != null) return
        viewModelScope.launch {
            _downloadingAttachmentId.value = attachment.id
            when (val res = fileDownloader.download(attachment.url, attachment.title)) {
                is DiaryResult.Success -> {
                    val (file, uri, mime) = ExportManager.saveAttachmentToFile(appContext, res.data)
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
            _downloadingAttachmentId.value = null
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

    fun addPersonalHomework(subject: SubjectOption, date: LocalDate, text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            repository.addPersonalHomework(studentId, subject.id, subject.name, date, text)
            _isAddOpen.value = false
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            val today = LocalDate.now()
            _isRefreshing.value = true
            repository.syncHomework(studentId, today.minusDays(7), today.plusDays(14), force = true)
            _isRefreshing.value = false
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
