package ru.granit.diary.feature.grades

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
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
import ru.granit.diary.data.DiarySnapshots

enum class GradesViewMode {
    BY_SUBJECT,
    FEED,
    ATTENDANCE,
}

enum class AttendanceFilter {
    ALL,
    ABSENCES,
    REMARKS,
    SPECIAL,
}

enum class GradesFeedFilter {
    ALL,
    WEIGHTED,
    SPECIAL,
}

data class HonorRollForecast(
    val totalSubjects: Int = 0,
    val projectedFives: Int = 0,
    val projectedFours: Int = 0,
    val projectedThreesOrLess: Int = 0,
    val borderlineToFive: Int = 0,
    val borderlineToFour: Int = 0,
    val isExcellentTrack: Boolean = false,
    val isGoodTrack: Boolean = false,
)

data class SubjectGradeRow(
    val subjectId: String,
    val subjectName: String,
    val grades: List<Grade>,
    val average: Double?,
    val projectedFinal: Int?,
    val finalGrade: FinalGrade?,
    val borderStatus: BorderStatus,
)

data class ArchiveSubjectFinalRow(
    val subjectId: String,
    val subjectName: String,
    val finals: List<FinalGrade>,
)

data class GradesUiState(
    val periods: List<Period> = emptyList(),
    val selectedPeriodId: String? = null,
    val selectedArchiveYearStart: Int? = null,
    val availableArchiveYears: List<Int> = emptyList(),
    val isArchiveYear: Boolean = false,
    val hasArchiveFinals: Boolean = false,
    val archiveFinalRows: List<ArchiveSubjectFinalRow> = emptyList(),
    val viewMode: GradesViewMode = GradesViewMode.BY_SUBJECT,
    val attendanceFilter: AttendanceFilter = AttendanceFilter.ALL,
    val feedFilter: GradesFeedFilter = GradesFeedFilter.ALL,
    val searchQuery: String = "",
    val roundingThreshold: Double = 4.50,
    val overallAverage: Double? = null,
    val distribution: GradeDistribution = GradeDistribution(),
    val subjects: List<SubjectGradeRow> = emptyList(),
    val feed: List<Grade> = emptyList(),
    val attendanceItems: List<Grade> = emptyList(),
    val absencesCount: Int = 0,
    val latesCount: Int = 0,
    val remarksCount: Int = 0,
    val specialMarksCount: Int = 0,
    val honorRollForecast: HonorRollForecast = HonorRollForecast(),
    val isRefreshing: Boolean = false,
    val syncError: DiaryError? = null,
    val lastSyncEpochMillis: Long? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class GradesViewModel(
    private val repository: DiaryRepository,
    preferencesStore: UserPreferencesStore,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val _viewMode = MutableStateFlow(
        savedStateHandle.get<String>(KEY_VIEW_MODE)
            ?.let { runCatching { GradesViewMode.valueOf(it) }.getOrNull() }
            ?: GradesViewMode.BY_SUBJECT,
    )
    private val _attendanceFilter = MutableStateFlow(
        savedStateHandle.get<String>(KEY_ATT_FILTER)
            ?.let { runCatching { AttendanceFilter.valueOf(it) }.getOrNull() }
            ?: AttendanceFilter.ALL,
    )
    private val _feedFilter = MutableStateFlow(GradesFeedFilter.ALL)
    private val _searchQuery = MutableStateFlow("")
    private val _isRefreshing = MutableStateFlow(false)
    private val _archiveYearStart = MutableStateFlow<Int?>(null)
    private var lastStudentId: String? = null
    private var archiveSyncJob: kotlinx.coroutines.Job? = null

    private val currentYearStart: Int
        get() {
            val today = ru.granit.diary.data.AppClock.today.value
            return if (today.monthValue >= 9) today.year else today.year - 1
        }

    private fun academicYearStartOf(date: java.time.LocalDate): Int =
        if (date.monthValue >= 9) date.year else date.year - 1

    private fun realPeriodsForYear(allPeriods: List<Period>, yearStart: Int): List<Period> =
        allPeriods.filter { academicYearStartOf(it.startDate) == yearStart }

    private fun buildArchivePeriods(yearStart: Int): List<Period> {
        val q1 = Period("arch_${yearStart}_q1", "1 четв.", "1 четв. $yearStart/${yearStart + 1}", ru.granit.diary.core.model.entity.PeriodType.QUARTER, java.time.LocalDate.of(yearStart, 9, 1), java.time.LocalDate.of(yearStart, 10, 31))
        val q2 = Period("arch_${yearStart}_q2", "2 четв.", "2 четв. $yearStart/${yearStart + 1}", ru.granit.diary.core.model.entity.PeriodType.QUARTER, java.time.LocalDate.of(yearStart, 11, 1), java.time.LocalDate.of(yearStart, 12, 31))
        val q3 = Period("arch_${yearStart}_q3", "3 четв.", "3 четв. $yearStart/${yearStart + 1}", ru.granit.diary.core.model.entity.PeriodType.QUARTER, java.time.LocalDate.of(yearStart + 1, 1, 1), java.time.LocalDate.of(yearStart + 1, 3, 31))
        val q4 = Period("arch_${yearStart}_q4", "4 четв.", "4 четв. $yearStart/${yearStart + 1}", ru.granit.diary.core.model.entity.PeriodType.QUARTER, java.time.LocalDate.of(yearStart + 1, 4, 1), java.time.LocalDate.of(yearStart + 1, 5, 31))
        val yr = Period("arch_${yearStart}_year", "Год", "Архив $yearStart/${yearStart + 1}", ru.granit.diary.core.model.entity.PeriodType.YEAR, q1.startDate, q4.endDate)
        return listOf(q1, q2, q3, q4, yr)
    }

    private val studentIdFlow = DiarySnapshots.activeStudentIdFlow(repository)
    private val basePeriodSelectionFlow = DiarySnapshots.academicPeriodSelectionFlow(repository, studentIdFlow)
    private val allFinalGradesFlow = studentIdFlow.flatMapLatest { studentId ->
        if (studentId == null) flowOf(emptyList())
        else repository.observeAllFinalGrades(studentId)
    }

    private val archiveYearsFlow = combine(basePeriodSelectionFlow, allFinalGradesFlow) { base, allFinals ->
        buildSet {
            base.periods.forEach { add(academicYearStartOf(it.startDate)) }
            allFinals.forEach { fg ->
                val ys = parseArchiveYearFromPeriodId(fg.periodId)
                    ?: fg.date?.let { if (it.monthValue >= 9) it.year else it.year - 1 }
                if (ys != null) add(ys)
            }
        }.filter { it < currentYearStart }.sortedDescending()
    }.distinctUntilChanged()

    private fun parseArchiveYearFromPeriodId(periodId: String): Int? {
        if (!periodId.startsWith("arch_")) return null
        return periodId.removePrefix("arch_").substringBefore("_").toIntOrNull()
    }

    private val periodSelectionFlow = combine(
        basePeriodSelectionFlow,
        _archiveYearStart,
        repository.selectedPeriodIdFlow,
    ) { base, archiveYear, explicit ->
        if (archiveYear == null) {
            val currentYearPeriods = realPeriodsForYear(base.periods, currentYearStart)
                .ifEmpty { base.periods }
            val active = currentYearPeriods.firstOrNull { it.id == explicit }
                ?: currentYearPeriods.firstOrNull { it.isCurrent }
                ?: base.active
            base.copy(periods = currentYearPeriods, active = active)
        } else {
            val realArchPeriods = realPeriodsForYear(base.periods, archiveYear)
            val archPeriods = realArchPeriods.ifEmpty { buildArchivePeriods(archiveYear) }
            val active = archPeriods.firstOrNull { it.id == explicit }
                ?: archPeriods.firstOrNull { it.type == ru.granit.diary.core.model.entity.PeriodType.YEAR }
                ?: archPeriods.last()
            base.copy(periods = archPeriods, active = active)
        }
    }

    private val gradesFlow = combine(studentIdFlow, periodSelectionFlow) { studentId, sel ->
        studentId to sel.active
    }.flatMapLatest { (studentId, period) ->
        if (studentId == null || period == null) flowOf(emptyList())
        else repository.observeGradesInRange(studentId, period.startDate, period.endDate)
    }

    private val finalGradesFlow = combine(studentIdFlow, periodSelectionFlow) { studentId, sel ->
        studentId to sel.active?.id
    }.flatMapLatest { (studentId, periodId) ->
        if (studentId == null || periodId == null) flowOf(emptyList())
        else repository.observeFinalGrades(studentId, periodId)
    }

    val uiState: StateFlow<GradesUiState> = combine(
        combine(periodSelectionFlow, archiveYearsFlow) { sel, archYears -> sel to archYears },
        combine(_viewMode, _attendanceFilter, _isRefreshing, _feedFilter, _searchQuery) { a, b, c, ff, q ->
            GradesFilterState(a, b, c, ff, q)
        },
        combine(gradesFlow, finalGradesFlow, allFinalGradesFlow) { g, f, allF -> Triple(g, f, allF) },
        combine(preferencesStore.preferencesFlow, repository.observeSyncStatus()) { p, s -> p to s },
    ) { (sel, archiveYears), fs, (grades, finals, allFinals), (prefs, syncStatus) ->
        val mode = fs.mode
        val attFilter = fs.attFilter
        val refreshing = fs.refreshing
        val feedFilter = fs.feedFilter
        val q = fs.searchQuery.trim().lowercase()
        val periods = sel.periods
        val periodId = sel.active?.id
        val selectedArchYear = _archiveYearStart.value
        val threshold = prefs.roundingThreshold
        val finalBySubject = finals.associateBy { it.subjectId }
        val finalByName = finals.associateBy { it.subjectName.lowercase() }
        val archiveYearFinals = if (selectedArchYear != null) {
            allFinals.filter { fg ->
                val ys = parseArchiveYearFromPeriodId(fg.periodId)
                    ?: fg.date?.let { if (it.monthValue >= 9) it.year else it.year - 1 }
                ys == selectedArchYear
            }
        } else {
            emptyList()
        }
        val archiveRows = archiveYearFinals
            .groupBy { it.subjectName }
            .map { (subjName, list) ->
                val sorted = list
                    .sortedWith(
                        compareBy<FinalGrade> {
                            when (it.estimateTypeCode) {
                                "3011" -> 0 // Годовая
                                "3012", "5544" -> 1 // Экзамен
                                "3013" -> 2 // Итоговая
                                else -> 3
                            }
                        }.thenByDescending { it.date != null },
                    )
                    .distinctBy { it.estimateTypeCode ?: it.estimateTypeName.orEmpty() }
                ArchiveSubjectFinalRow(
                    subjectId = sorted.first().subjectId,
                    subjectName = subjName,
                    finals = sorted,
                )
            }
            .filter { q.isEmpty() || q in it.subjectName.lowercase() }
            .sortedBy { it.subjectName }
        val hasArchiveFinals = archiveYearFinals.isNotEmpty()
        val archiveGradesAsDomain = archiveYearFinals.mapNotNull { fg ->
            val v = fg.value ?: return@mapNotNull null
            Grade(
                id = "${fg.periodId}_${fg.subjectId}_${fg.estimateTypeCode.orEmpty()}",
                subjectId = fg.subjectId,
                subjectName = fg.subjectName,
                date = fg.date ?: java.time.LocalDate.of((selectedArchYear ?: currentYearStart) + 1, 5, 31),
                value = v,
                rawValue = fg.rawValue,
                periodId = fg.periodId,
                isAttendanceMark = false,
            )
        }
        val effectiveForSummary = if (selectedArchYear != null && grades.isEmpty() && archiveGradesAsDomain.isNotEmpty()) {
            archiveGradesAsDomain
        } else {
            grades
        }
        val overallSummary = GradeCalculator.summarize(effectiveForSummary, roundingThreshold = threshold)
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
            .filter { q.isEmpty() || q in it.subjectName.lowercase() }
            .sortedBy { it.subjectName }

        val nonNumeric = grades.filter { it.isAttendanceMark || it.isRemark || it.isSpecialMark }.sortedByDescending { it.date }
        val absences = nonNumeric.count { it.isAbsence }
        val lates = nonNumeric.count { it.isLate }
        val remarks = nonNumeric.count { it.isRemark }
        val specials = nonNumeric.count { it.isSpecialMark }
        val filteredAttendance = when (attFilter) {
            AttendanceFilter.ALL -> nonNumeric
            AttendanceFilter.ABSENCES -> nonNumeric.filter { it.isAbsence || it.isLate }
            AttendanceFilter.REMARKS -> nonNumeric.filter { it.isRemark }
            AttendanceFilter.SPECIAL -> nonNumeric.filter { it.isSpecialMark }
        }.filter {
            q.isEmpty() || q in it.subjectName.lowercase() || it.comment?.lowercase()?.contains(q) == true
        }
        val filteredFeed = grades
            .filter { g ->
                val filterOk = when (feedFilter) {
                    GradesFeedFilter.ALL -> true
                    GradesFeedFilter.WEIGHTED -> g.isNumeric && g.weight > 1.01
                    GradesFeedFilter.SPECIAL -> g.isSpecialMark
                }
                val queryOk = q.isEmpty() ||
                    q in g.subjectName.lowercase() ||
                    g.workType?.lowercase()?.contains(q) == true ||
                    g.comment?.lowercase()?.contains(q) == true
                filterOk && queryOk
            }
            .sortedByDescending { it.date }

        val withProjected = rows.filter { (it.finalGrade?.value ?: it.projectedFinal) != null }
        val fives = withProjected.count { (it.finalGrade?.value ?: it.projectedFinal) == 5 }
        val fours = withProjected.count { (it.finalGrade?.value ?: it.projectedFinal) == 4 }
        val threesOrLess = withProjected.count { (it.finalGrade?.value ?: it.projectedFinal ?: 5) <= 3 }
        val borderToFive = rows.count { it.projectedFinal == 4 && it.borderStatus == BorderStatus.CHANCE_UP }
        val borderToFour = rows.count { it.projectedFinal == 3 && it.borderStatus == BorderStatus.CHANCE_UP }
        val forecast = HonorRollForecast(
            totalSubjects = withProjected.size,
            projectedFives = fives,
            projectedFours = fours,
            projectedThreesOrLess = threesOrLess,
            borderlineToFive = borderToFive,
            borderlineToFour = borderToFour,
            isExcellentTrack = withProjected.isNotEmpty() && fives == withProjected.size,
            isGoodTrack = withProjected.isNotEmpty() && threesOrLess == 0,
        )

        val orderedPeriods = periods.sortedWith(
            compareBy<Period> { it.type.ordinal }.thenBy { it.startDate }.thenBy { it.id },
        )
        GradesUiState(
            periods = orderedPeriods,
            selectedPeriodId = periodId,
            selectedArchiveYearStart = _archiveYearStart.value,
            availableArchiveYears = archiveYears,
            isArchiveYear = _archiveYearStart.value != null,
            hasArchiveFinals = hasArchiveFinals,
            archiveFinalRows = archiveRows,
            viewMode = mode,
            attendanceFilter = attFilter,
            feedFilter = feedFilter,
            searchQuery = fs.searchQuery,
            roundingThreshold = threshold,
            overallAverage = overallSummary.average,
            distribution = overallSummary.distribution,
            subjects = rows,
            feed = filteredFeed,
            attendanceItems = filteredAttendance,
            absencesCount = absences,
            latesCount = lates,
            remarksCount = remarks,
            specialMarksCount = specials,
            honorRollForecast = forecast,
            isRefreshing = refreshing,
            syncError = syncStatus.lastError,
            lastSyncEpochMillis = syncStatus.lastSuccessEpochMillis,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = GradesUiState(),
        )

    init {
        // Не дублируем сетевой запрос, если оценки уже загружены в кэше Room.
        viewModelScope.launch {
            studentIdFlow.collect { studentId ->
                if (studentId != lastStudentId) {
                    val prev = lastStudentId
                    lastStudentId = studentId
                    if (prev != null) {
                        archiveSyncJob?.cancel()
                        _archiveYearStart.value = null
                        repository.setSelectedPeriodId(null)
                    }
                }
                if (studentId != null) {
                    if (uiState.value.subjects.isEmpty()) {
                        repository.bootstrapStudent(studentId)
                    } else {
                        repository.syncYearlyFinalGrades(studentId, force = false)
                    }
                }
            }
        }
    }

    fun selectArchiveYear(yearStart: Int?) {
        archiveSyncJob?.cancel()
        _archiveYearStart.value = yearStart
        if (yearStart == null) {
            repository.setSelectedPeriodId(null)
            _isRefreshing.value = false
            return
        }
        archiveSyncJob = viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            _isRefreshing.value = true
            try {
                repository.syncYearlyFinalGrades(studentId, force = false)
                val allPeriods = repository.observeAcademicPeriods(studentId).firstOrNull().orEmpty()
                val realPeriods = realPeriodsForYear(allPeriods, yearStart)
                val resolvedPeriod = realPeriods.firstOrNull { it.type == ru.granit.diary.core.model.entity.PeriodType.YEAR }
                    ?: realPeriods.lastOrNull()
                    ?: buildArchivePeriods(yearStart).last()
                repository.setSelectedPeriodId(resolvedPeriod.id)
                repository.syncGrades(studentId, resolvedPeriod, detectNewGrades = false, force = false)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun selectPeriod(period: Period) {
        archiveSyncJob?.cancel()
        repository.setSelectedPeriodId(period.id)
        archiveSyncJob = viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            val force = period.id.startsWith("arch_") || _archiveYearStart.value != null
            _isRefreshing.value = true
            try {
                repository.syncGrades(studentId, period, detectNewGrades = false, force = force)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun selectViewMode(mode: GradesViewMode) {
        _viewMode.value = mode
        savedStateHandle[KEY_VIEW_MODE] = mode.name
    }

    fun selectAttendanceFilter(filter: AttendanceFilter) {
        _attendanceFilter.value = filter
        savedStateHandle[KEY_ATT_FILTER] = filter.name
    }

    fun selectFeedFilter(filter: GradesFeedFilter) {
        _feedFilter.value = filter
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun refresh() {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            val state = uiState.value
            _isRefreshing.value = true
            try {
                val period = state.periods.firstOrNull { it.id == state.selectedPeriodId }
                if (period != null) {
                    repository.syncGrades(studentId, period, detectNewGrades = false, force = true)
                }
                repository.syncYearlyFinalGrades(studentId, force = true)
            } finally {
                _isRefreshing.value = false
            }
        }
    }
}

private data class GradesFilterState(
    val mode: GradesViewMode,
    val attFilter: AttendanceFilter,
    val refreshing: Boolean,
    val feedFilter: GradesFeedFilter,
    val searchQuery: String,
)

private const val KEY_VIEW_MODE = "grades_view_mode"
private const val KEY_ATT_FILTER = "grades_att_filter"
