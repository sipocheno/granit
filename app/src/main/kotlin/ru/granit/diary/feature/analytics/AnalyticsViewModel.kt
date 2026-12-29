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
import ru.granit.diary.core.model.calculator.AnalyticsCalculator
import ru.granit.diary.core.model.calculator.AnalyticsReport
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.DiaryRepository

data class AnalyticsUiState(
    val periods: List<Period> = emptyList(),
    val selectedPeriodId: String? = null,
    val roundingThreshold: Double = 4.50,
    val report: AnalyticsReport? = null,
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

    private val studentIdFlow = repository.sessionFlow
        .map { it?.selectedStudentId }
        .distinctUntilChanged()

    private val periodsFlow = studentIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observePeriods(id)
    }.map { periods ->
        periods.sortedWith(compareBy<Period> { it.type.ordinal }.thenBy { it.startDate }.thenBy { it.id })
    }

    private val activePeriodPairFlow = combine(periodsFlow, repository.selectedPeriodIdFlow) { ordered, explicit ->
        val active = ordered.firstOrNull { it.id == explicit }
            ?: ordered.firstOrNull { it.isCurrent }
            ?: ordered.firstOrNull()
        val prev = active?.let { current ->
            ordered
                .filter { it.type == current.type && it.endDate.isBefore(current.startDate) }
                .maxByOrNull { it.endDate }
        }
        active to prev
    }.distinctUntilChanged()

    private val periodGradesFlow = combine(studentIdFlow, activePeriodPairFlow) { sid, (active, _) ->
        sid to active
    }.flatMapLatest { (sid, period) ->
        if (sid == null || period == null) flowOf(emptyList())
        else repository.observeGradesInRange(sid, period.startDate, period.endDate)
    }

    private val prevGradesFlow = combine(studentIdFlow, activePeriodPairFlow) { sid, (_, prev) ->
        sid to prev
    }.flatMapLatest { (sid, prev) ->
        if (sid == null || prev == null) flowOf(emptyList())
        else repository.observeGradesInRange(sid, prev.startDate, prev.endDate)
    }

    private val finalsFlow = combine(studentIdFlow, activePeriodPairFlow) { sid, (active, _) ->
        sid to active?.id
    }.flatMapLatest { (sid, pid) ->
        if (sid == null || pid == null) flowOf(emptyList())
        else repository.observeFinalGrades(sid, pid)
    }

    private val lessonsFlow = combine(studentIdFlow, activePeriodPairFlow) { sid, (active, _) ->
        sid to active
    }.flatMapLatest { (sid, period) ->
        if (sid == null || period == null) flowOf(emptyList())
        else repository.observeLessonsInRange(sid, period.startDate, period.endDate)
    }

    private val homeworksFlow = studentIdFlow.flatMapLatest { sid ->
        if (sid == null) flowOf(emptyList()) else repository.observeAllHomework(sid)
    }

    private val teachersCountFlow = studentIdFlow.flatMapLatest { sid ->
        if (sid == null) flowOf(0) else repository.observeTeachers(sid).map { it.size }
    }

    val uiState: StateFlow<AnalyticsUiState> = combine(
        combine(periodsFlow, activePeriodPairFlow) { periods, pair -> periods to pair },
        combine(periodGradesFlow, prevGradesFlow, finalsFlow) { g, p, f -> Triple(g, p, f) },
        combine(lessonsFlow, homeworksFlow, teachersCountFlow) { l, h, t -> Triple(l, h, t) },
        combine(preferencesStore.preferencesFlow, _isRefreshing, repository.observeSyncStatus()) { pr, r, s -> Triple(pr, r, s) },
    ) { (periods, pair), (grades, prevGrades, finals), (lessons, homeworks, teachersCount), (prefs, refreshing, syncStatus) ->
        val (active, prev) = pair
        val filteredHomeworks = if (active != null) {
            homeworks.filter { !it.date.isBefore(active.startDate) && !it.date.isAfter(active.endDate) }
        } else {
            homeworks
        }
        val report = if (active != null) {
            AnalyticsCalculator.compute(
                grades = grades,
                finalGrades = finals,
                lessons = lessons,
                homeworks = filteredHomeworks,
                teachersCount = teachersCount,
                roundingThreshold = prefs.roundingThreshold,
                previousPeriodLabel = prev?.title,
                previousPeriodGrades = prevGrades,
            )
        } else {
            null
        }
        AnalyticsUiState(
            periods = periods,
            selectedPeriodId = active?.id,
            roundingThreshold = prefs.roundingThreshold,
            report = report,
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
            repository.syncGrades(studentId, period, detectNewGrades = false)
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            val state = uiState.value
            val period = state.periods.firstOrNull { it.id == state.selectedPeriodId } ?: return@launch
            _isRefreshing.value = true
            repository.syncGrades(studentId, period, detectNewGrades = false)
            repository.syncTeachers(studentId)
            _isRefreshing.value = false
        }
    }
}
