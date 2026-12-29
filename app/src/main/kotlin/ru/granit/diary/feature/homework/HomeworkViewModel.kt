package ru.granit.diary.feature.homework

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.DayOfWeek
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.data.SubjectOption

enum class HomeworkFilter {
    ACTIVE,
    DONE,
}

data class HomeworkUiState(
    val filter: HomeworkFilter = HomeworkFilter.ACTIVE,
    val selectedDate: LocalDate? = null,
    val dayStripDates: List<LocalDate> = emptyList(),
    val datesWithUndoneHomework: Set<LocalDate> = emptySet(),
    val selectedSubjectId: String? = null,
    val subjects: List<SubjectOption> = emptyList(),
    val groupedByDate: Map<LocalDate, List<Homework>> = emptyMap(),
    val isRefreshing: Boolean = false,
    val isAddDialogOpen: Boolean = false,
    val syncError: DiaryError? = null,
    val lastSyncEpochMillis: Long? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeworkViewModel(
    private val repository: DiaryRepository,
    preferencesStore: UserPreferencesStore,
) : ViewModel() {

    private val _filter = MutableStateFlow(HomeworkFilter.ACTIVE)
    private val _selectedDate = MutableStateFlow<LocalDate?>(null)
    private val _selectedSubjectId = MutableStateFlow<String?>(null)
    private val _isRefreshing = MutableStateFlow(false)
    private val _isAddOpen = MutableStateFlow(false)

    private val studentIdFlow = repository.sessionFlow
        .map { it?.selectedStudentId }
        .distinctUntilChanged()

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
        combine(_isRefreshing, _isAddOpen, preferencesStore.preferencesFlow) { a, b, c -> Triple(a, b, c) },
        repository.observeSyncStatus(),
    ) { allItems, subjects, (filter, selectedDate, subjectId), (refreshing, addOpen, prefs), syncStatus ->
        val today = LocalDate.now()
        val stripDates = buildList {
            var d = today.minusDays(7)
            val end = today.plusDays(14)
            while (!d.isAfter(end)) {
                if (prefs.showSunday || d.dayOfWeek != DayOfWeek.SUNDAY) {
                    add(d)
                }
                d = d.plusDays(1)
            }
        }
        val meaningfulItems = allItems.filter { it.isMeaningful }
        val undoneDates = meaningfulItems.filter { !it.isCompleted }.map { it.date }.toSet()

        val filtered = meaningfulItems.filter { item ->
            val subjectOk = subjectId == null || item.subjectId == subjectId
            val dateOk = if (selectedDate != null) {
                item.date == selectedDate
            } else {
                when (filter) {
                    HomeworkFilter.ACTIVE -> !item.isCompleted && !item.date.isBefore(today)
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
            selectedDate = selectedDate,
            dayStripDates = stripDates,
            datesWithUndoneHomework = undoneDates,
            selectedSubjectId = subjectId,
            subjects = subjects,
            groupedByDate = grouped,
            isRefreshing = refreshing,
            isAddDialogOpen = addOpen,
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
            repository.syncHomework(studentId, today.minusDays(7), today.plusDays(14))
            _isRefreshing.value = false
        }
    }
}
