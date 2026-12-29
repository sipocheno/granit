package ru.granit.diary.feature.grades

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import ru.granit.diary.core.model.calculator.BorderStatus
import ru.granit.diary.core.model.calculator.GradeCalculator
import ru.granit.diary.core.model.calculator.GradeDistribution
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.DiaryRepository

enum class GradesViewMode {
    BY_SUBJECT,
    FEED,
    ATTENDANCE,
}

enum class AttendanceFilter {
    ALL,
    ABSENCES,
    REMARKS,
}

data class SubjectGradeRow(
    val subjectId: String,
    val subjectName: String,
    val grades: List<Grade>,
    val average: Double?,
    val projectedFinal: Int?,
    val finalGrade: FinalGrade?,
    val borderStatus: BorderStatus,
)

data class GradesUiState(
    val periods: List<Period> = emptyList(),
    val selectedPeriodId: String? = null,
    val viewMode: GradesViewMode = GradesViewMode.BY_SUBJECT,
    val attendanceFilter: AttendanceFilter = AttendanceFilter.ALL,
    val roundingThreshold: Double = 4.50,
    val overallAverage: Double? = null,
    val distribution: GradeDistribution = GradeDistribution(),
    val subjects: List<SubjectGradeRow> = emptyList(),
    val feed: List<Grade> = emptyList(),
    val attendanceItems: List<Grade> = emptyList(),
    val absencesCount: Int = 0,
    val latesCount: Int = 0,
    val remarksCount: Int = 0,
    val isRefreshing: Boolean = false,
    val syncError: DiaryError? = null,
    val lastSyncEpochMillis: Long? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class GradesViewModel(
    private val repository: DiaryRepository,
    preferencesStore: UserPreferencesStore,
) : ViewModel() {

    private val _selectedPeriodId = MutableStateFlow<String?>(null)
    private val _viewMode = MutableStateFlow(GradesViewMode.BY_SUBJECT)
    private val _attendanceFilter = MutableStateFlow(AttendanceFilter.ALL)
    private val _isRefreshing = MutableStateFlow(false)

    private val studentIdFlow = repository.sessionFlow
        .map { it?.selectedStudentId }
        .distinctUntilChanged()

    private val periodsFlow = studentIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observePeriods(id)
    }

    private val activePeriodFlow = combine(periodsFlow, _selectedPeriodId) { periods, explicit ->
        val ordered = periods.sortedWith(
            compareBy<Period> { it.type.ordinal }.thenBy { it.startDate }.thenBy { it.id },
        )
        ordered.firstOrNull { it.id == explicit }
            ?: ordered.firstOrNull { it.isCurrent }
            ?: ordered.firstOrNull()
    }.distinctUntilChanged()

    private val gradesFlow = combine(studentIdFlow, activePeriodFlow) { studentId, period ->
        studentId to period
    }.flatMapLatest { (studentId, period) ->
        if (studentId == null || period == null) flowOf(emptyList())
        else repository.observeGradesInRange(studentId, period.startDate, period.endDate)
    }

    private val finalGradesFlow = combine(studentIdFlow, activePeriodFlow) { studentId, period ->
        studentId to period?.id
    }.flatMapLatest { (studentId, periodId) ->
        if (studentId == null || periodId == null) flowOf(emptyList())
        else repository.observeFinalGrades(studentId, periodId)
    }

    val uiState: StateFlow<GradesUiState> = combine(
        combine(periodsFlow, activePeriodFlow) { a, b -> a to b?.id },
        combine(_viewMode, _attendanceFilter, _isRefreshing) { a, b, c -> Triple(a, b, c) },
        combine(gradesFlow, finalGradesFlow) { g, f -> g to f },
        combine(preferencesStore.preferencesFlow, repository.observeSyncStatus()) { p, s -> p to s },
    ) { (periods, periodId), (mode, attFilter, refreshing), (grades, finals), (prefs, syncStatus) ->
        val threshold = prefs.roundingThreshold
        val finalBySubject = finals.associateBy { it.subjectId }
        val finalByName = finals.associateBy { it.subjectName.lowercase() }
        val overallSummary = GradeCalculator.summarize(grades, roundingThreshold = threshold)
        val rows = grades
            .groupBy { it.subjectId }
            .map { (subjectId, list) ->
                val sorted = list.sortedByDescending { it.date }
                val subjectName = sorted.first().subjectName
                val summary = GradeCalculator.summarize(sorted, roundingThreshold = threshold)
                SubjectGradeRow(
                    subjectId = subjectId,
                    subjectName = subjectName,
                    grades = sorted,
                    average = summary.average,
                    projectedFinal = summary.projectedFinal,
                    finalGrade = finalBySubject[subjectId] ?: finalByName[subjectName.lowercase()],
                    borderStatus = summary.borderStatus,
                )
            }
            .sortedBy { it.subjectName }

        val nonNumeric = grades.filter { it.isAttendanceMark || it.rawValue == "!" }.sortedByDescending { it.date }
        val absences = nonNumeric.count { it.rawValue == "н" }
        val lates = nonNumeric.count { it.rawValue == "о" }
        val remarks = nonNumeric.count { it.rawValue == "!" }
        val filteredAttendance = when (attFilter) {
            AttendanceFilter.ALL -> nonNumeric
            AttendanceFilter.ABSENCES -> nonNumeric.filter { it.rawValue == "н" || it.rawValue == "о" }
            AttendanceFilter.REMARKS -> nonNumeric.filter { it.rawValue == "!" }
        }

        val orderedPeriods = periods.sortedWith(
            compareBy<Period> { it.type.ordinal }.thenBy { it.startDate }.thenBy { it.id },
        )
        GradesUiState(
            periods = orderedPeriods,
            selectedPeriodId = periodId,
            viewMode = mode,
            attendanceFilter = attFilter,
            roundingThreshold = threshold,
            overallAverage = overallSummary.average,
            distribution = overallSummary.distribution,
            subjects = rows,
            feed = grades.sortedByDescending { it.date },
            attendanceItems = filteredAttendance,
            absencesCount = absences,
            latesCount = lates,
            remarksCount = remarks,
            isRefreshing = refreshing,
            syncError = syncStatus.lastError,
            lastSyncEpochMillis = syncStatus.lastSuccessEpochMillis,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GradesUiState(),
    )

    init {
        // Не дублируем сетевой запрос, если оценки уже загружены в кэше Room.
        viewModelScope.launch {
            studentIdFlow.collect { studentId ->
                if (studentId != null && uiState.value.subjects.isEmpty()) {
                    repository.bootstrapStudent(studentId)
                }
            }
        }
    }

    fun selectPeriod(period: Period) {
        _selectedPeriodId.value = period.id
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            repository.syncGrades(studentId, period, detectNewGrades = false)
        }
    }

    fun selectViewMode(mode: GradesViewMode) {
        _viewMode.value = mode
    }

    fun selectAttendanceFilter(filter: AttendanceFilter) {
        _attendanceFilter.value = filter
    }

    fun refresh() {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            val state = uiState.value
            val period = state.periods.firstOrNull { it.id == state.selectedPeriodId } ?: return@launch
            _isRefreshing.value = true
            repository.syncGrades(studentId, period, detectNewGrades = false)
            _isRefreshing.value = false
        }
    }
}
