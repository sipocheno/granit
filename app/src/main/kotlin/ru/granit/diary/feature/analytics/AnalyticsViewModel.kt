package ru.granit.diary.feature.analytics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.granit.diary.core.model.calculator.AcademicCalendarCalculator
import ru.granit.diary.core.model.calculator.AcademicCalendarSnapshot
import ru.granit.diary.core.model.calculator.AnalyticsCalculator
import ru.granit.diary.core.model.calculator.AnalyticsReport
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.data.DiarySnapshots

enum class AnalyticsSection(val label: String) {
    OVERVIEW("Обзор"),
    SUBJECTS("Предметы"),
    TIME("Время"),
    STUDY("Учёба"),
}

data class AnalyticsUiState(
    val periods: List<Period> = emptyList(),
    val selectedPeriodId: String? = null,
    val selectedSection: AnalyticsSection = AnalyticsSection.OVERVIEW,
    val advancedModeEnabled: Boolean = false,
    val roundingThreshold: Double = 4.50,
    val report: AnalyticsReport? = null,
    val calendar: AcademicCalendarSnapshot? = null,
    val isRefreshing: Boolean = false,
    val syncError: DiaryError? = null,
    val lastSyncEpochMillis: Long? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class AnalyticsViewModel(
    private val repository: DiaryRepository,
    preferencesStore: UserPreferencesStore,
) : ViewModel() {

    private val _isRefreshing = MutableStateFlow(false)
    private val _selectedSection = MutableStateFlow(AnalyticsSection.OVERVIEW)
    @Volatile
    private var cachedReportKey: Int? = null
    @Volatile
    private var cachedReport: AnalyticsReport? = null

    private val studentIdFlow = DiarySnapshots.activeStudentIdFlow(repository)
    private val periodSelectionFlow = DiarySnapshots.academicPeriodSelectionFlow(repository, studentIdFlow)

    private val allPeriodsFlow = studentIdFlow.flatMapLatest { sid ->
        if (sid == null) flowOf(emptyList()) else repository.observePeriods(sid)
    }

    private val periodGradesFlow = combine(studentIdFlow, periodSelectionFlow) { sid, sel ->
        sid to sel.active
    }.flatMapLatest { (sid, period) ->
        if (sid == null || period == null) flowOf(emptyList())
        else repository.observeGradesInRange(sid, period.startDate, period.endDate)
    }

    private val prevGradesFlow = combine(studentIdFlow, periodSelectionFlow) { sid, sel ->
        sid to sel.previous
    }.flatMapLatest { (sid, prev) ->
        if (sid == null || prev == null) flowOf(emptyList())
        else repository.observeGradesInRange(sid, prev.startDate, prev.endDate)
    }

    private val finalsFlow = combine(studentIdFlow, periodSelectionFlow) { sid, sel ->
        sid to sel.active?.id
    }.flatMapLatest { (sid, pid) ->
        if (sid == null || pid == null) flowOf(emptyList())
        else repository.observeFinalGrades(sid, pid)
    }

    private val lessonsFlow = combine(studentIdFlow, periodSelectionFlow) { sid, sel ->
        sid to sel.active
    }.flatMapLatest { (sid, period) ->
        if (sid == null || period == null) flowOf(emptyList())
        else repository.observeLessonsInRange(sid, period.startDate, period.endDate)
    }

    private val homeworksFlow = studentIdFlow.flatMapLatest { sid ->
        if (sid == null) flowOf(emptyList()) else repository.observeAllHomework(sid)
    }

    private val teachersCountFlow = studentIdFlow.flatMapLatest { sid ->
        if (sid == null) flowOf(0) else repository.observeTeachers(sid).map { it.size }.distinctUntilChanged()
    }

    val uiState: StateFlow<AnalyticsUiState> = combine(
        combine(periodSelectionFlow, allPeriodsFlow, _selectedSection) { sel, allP, section ->
            Triple(sel, allP, section)
        },
        combine(periodGradesFlow, prevGradesFlow, finalsFlow) { g, p, f -> Triple(g, p, f) },
        combine(lessonsFlow, homeworksFlow, teachersCountFlow) { l, h, t -> Triple(l, h, t) },
        combine(preferencesStore.preferencesFlow, _isRefreshing, repository.observeSyncStatus()) { pr, r, s -> Triple(pr, r, s) },
    ) { (sel, allPeriods, section), (grades, prevGrades, finals), (lessons, homeworks, teachersCount), (prefs, refreshing, syncStatus) ->
        val active = sel.active
        val prev = sel.previous
        val filteredHomeworks = if (active != null) {
            homeworks.filter { !it.date.isBefore(active.startDate) && !it.date.isAfter(active.endDate) }
        } else {
            homeworks
        }
        val report = if (active != null) {
            val cacheKey = listOf(
                active.id,
                grades.hashCode(),
                prevGrades.hashCode(),
                finals.hashCode(),
                lessons.size,
                filteredHomeworks.hashCode(),
                teachersCount,
                prefs.roundingThreshold.hashCode(),
                prefs.workTypeWeights.hashCode(),
            ).hashCode()
            if (cachedReportKey == cacheKey && cachedReport != null) {
                cachedReport
            } else {
                AnalyticsCalculator.compute(
                    grades = grades,
                    finalGrades = finals,
                    lessons = lessons,
                    homeworks = filteredHomeworks,
                    teachersCount = teachersCount,
                    roundingThreshold = prefs.roundingThreshold,
                    previousPeriodLabel = prev?.title,
                    previousPeriodGrades = prevGrades,
                ).also {
                    cachedReportKey = cacheKey
                    cachedReport = it
                }
            }
        } else {
            null
        }
        val effectiveSection = if (!prefs.advancedModeEnabled && section in listOf(AnalyticsSection.TIME, AnalyticsSection.STUDY)) {
            AnalyticsSection.OVERVIEW
        } else {
            section
        }
        AnalyticsUiState(
            periods = sel.periods,
            selectedPeriodId = active?.id,
            selectedSection = effectiveSection,
            advancedModeEnabled = prefs.advancedModeEnabled,
            roundingThreshold = prefs.roundingThreshold,
            report = report,
            calendar = AcademicCalendarCalculator.compute(allPeriods),
            isRefreshing = refreshing,
            syncError = syncStatus.lastError,
            lastSyncEpochMillis = syncStatus.lastSuccessEpochMillis,
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AnalyticsUiState(),
    )

    fun selectPeriod(period: Period) {
        repository.setSelectedPeriodId(period.id)
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            repository.syncGrades(studentId, period, detectNewGrades = false, force = false)
        }
    }

    fun selectSection(section: AnalyticsSection) {
        _selectedSection.value = section
    }

    fun refresh() {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            val state = uiState.value
            val period = state.periods.firstOrNull { it.id == state.selectedPeriodId } ?: return@launch
            _isRefreshing.value = true
            repository.syncGrades(studentId, period, detectNewGrades = false, force = true)
            repository.syncTeachers(studentId, force = true)
            repository.syncPeriods(studentId, force = true)
            _isRefreshing.value = false
        }
    }
}
