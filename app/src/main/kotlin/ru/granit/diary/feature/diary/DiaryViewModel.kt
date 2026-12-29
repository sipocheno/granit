package ru.granit.diary.feature.diary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.LocalTime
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.model.entity.Student
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.data.DiaryRepository

data class DayIndicator(
    val hasGrades: Boolean = false,
    val hasUndoneHomework: Boolean = false,
)

data class DiaryUiState(
    val selectedDate: LocalDate = LocalDate.now(),
    val today: LocalDate = LocalDate.now(),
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
    val students: List<Student> = emptyList(),
    val activeStudentId: String? = null,
    val nextSchoolDayDate: LocalDate? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class DiaryViewModel(
    private val repository: DiaryRepository,
    preferencesStore: UserPreferencesStore,
) : ViewModel() {

    private val _selectedDate = MutableStateFlow(LocalDate.now())
    private val _isRefreshing = MutableStateFlow(false)
    private val _selectedLessonId = MutableStateFlow<String?>(null)

    private val activeStudentIdFlow = repository.sessionFlow
        .map { it?.selectedStudentId }
        .distinctUntilChanged()

    private val activeWeekMondayFlow = _selectedDate
        .map { DateFormatting.mondayOf(it) }
        .distinctUntilChanged()

    private val loadedRangeFlow = combine(activeStudentIdFlow, activeWeekMondayFlow) { studentId, monday ->
        Triple(studentId, monday.minusWeeks(1), monday.plusWeeks(1).plusDays(6))
    }.flatMapLatest { (studentId, from, to) ->
        if (studentId == null) flowOf(emptyList())
        else repository.observeLessonsInRange(studentId, from, to)
    }

    private val currentPeriodIdFlow = activeStudentIdFlow.flatMapLatest { studentId ->
        if (studentId == null) flowOf(null)
        else repository.observePeriods(studentId).map { periods ->
            periods.firstOrNull { it.isCurrent }?.id ?: periods.firstOrNull()?.id
        }
    }

    val uiState: StateFlow<DiaryUiState> = combine(
        _selectedDate,
        preferencesStore.preferencesFlow,
        loadedRangeFlow,
        combine(repository.observeSyncStatus(), repository.observeLessonNotes(), repository.observeStudents()) { a, b, c ->
            Triple(a, b, c)
        },
        combine(_isRefreshing, _selectedLessonId, currentPeriodIdFlow, activeStudentIdFlow) { a, b, c, d ->
            DiaryControls(a, b, c, d)
        },
    ) { selectedDate, prefs, lessons, (syncStatus, notes, students), ctrl ->
        val refreshing = ctrl.isRefreshing
        val selectedLessonId = ctrl.selectedLessonId
        val periodId = ctrl.currentPeriodId
        val activeStudentId = ctrl.activeStudentId
        val today = LocalDate.now()
        val nowTime = LocalTime.now()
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
        val todayLessons = grouped[today].orEmpty()
        val lastLessonEnd = todayLessons.maxOfOrNull { it.endTime }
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
            .filter { it.isAfter(selectedDate) && grouped[it].orEmpty().isNotEmpty() }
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
            isRefreshing = refreshing,
            selectedLesson = selectedLessonId?.let { id -> lessons.firstOrNull { it.id == id } },
            syncError = syncStatus.lastError,
            lastSyncEpochMillis = syncStatus.lastSuccessEpochMillis,
            showTomorrowSuggestion = selectedDate == today && afterLessons,
            currentPeriodId = periodId,
            lessonNotes = notes,
            students = students,
            activeStudentId = activeStudentId,
            nextSchoolDayDate = nextWithLessons,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DiaryUiState(),
    )

    init {
        viewModelScope.launch {
            activeStudentIdFlow.collect { studentId ->
                if (studentId != null) {
                    repository.bootstrapStudent(studentId)
                }
            }
        }
    }

    fun selectDate(date: LocalDate) {
        val prevMonday = DateFormatting.mondayOf(_selectedDate.value)
        val newMonday = DateFormatting.mondayOf(date)
        _selectedDate.value = date
        if (prevMonday != newMonday) {
            viewModelScope.launch {
                val studentId = repository.getSession()?.selectedStudentId ?: return@launch
                refreshWeek(studentId, date, showIndicator = false)
            }
        }
    }

    fun jumpToToday() {
        selectDate(LocalDate.now())
    }

    fun jumpToNextSchoolDay() {
        val next = uiState.value.nextSchoolDayDate
            ?: DateFormatting.nextSchoolDay(_selectedDate.value, uiState.value.weekDays)
        selectDate(next)
    }

    fun saveLessonNote(lessonId: String, text: String) {
        viewModelScope.launch {
            repository.saveLessonNote(lessonId, text)
        }
    }

    fun selectStudent(studentId: String) {
        viewModelScope.launch {
            repository.selectStudent(studentId)
            repository.bootstrapStudent(studentId)
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            refreshWeek(studentId, _selectedDate.value, showIndicator = true)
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

    private suspend fun refreshWeek(studentId: String, date: LocalDate, showIndicator: Boolean) {
        if (showIndicator) _isRefreshing.value = true
        val monday = DateFormatting.mondayOf(date)
        repository.syncWeek(studentId, monday)
        if (showIndicator) _isRefreshing.value = false
    }
}

private data class DiaryControls(
    val isRefreshing: Boolean,
    val selectedLessonId: String?,
    val currentPeriodId: String?,
    val activeStudentId: String?,
)
