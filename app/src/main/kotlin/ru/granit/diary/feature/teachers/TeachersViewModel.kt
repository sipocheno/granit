package ru.granit.diary.feature.teachers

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
import ru.granit.diary.core.model.calculator.GradeCalculator
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.Teacher
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.DiaryRepository

data class TeacherSubjectStat(
    val subjectId: String,
    val subjectName: String,
    val average: Double?,
    val gradesCount: Int,
    val absencesCount: Int,
    val remarksCount: Int,
)

data class TeacherItemUi(
    val teacher: Teacher,
    val average: Double? = null,
    val gradesCount: Int = 0,
    val absencesCount: Int = 0,
    val remarksCount: Int = 0,
    val subjectStats: List<TeacherSubjectStat> = emptyList(),
)

data class TeachersUiState(
    val items: List<TeacherItemUi> = emptyList(),
    val query: String = "",
    val selectedTeacherId: String? = null,
    val roundingThreshold: Double = 4.50,
    val activePeriodId: String? = null,
    val isRefreshing: Boolean = false,
) {
    val selectedItem: TeacherItemUi?
        get() = selectedTeacherId?.let { id -> items.firstOrNull { it.teacher.id == id } }
}

@OptIn(ExperimentalCoroutinesApi::class)
class TeachersViewModel(
    private val repository: DiaryRepository,
    preferencesStore: UserPreferencesStore,
) : ViewModel() {

    private val _query = MutableStateFlow("")
    private val _selectedTeacherId = MutableStateFlow<String?>(null)
    private val _isRefreshing = MutableStateFlow(false)

    private val studentIdFlow = repository.sessionFlow
        .map { it?.selectedStudentId }
        .distinctUntilChanged()

    private val teachersFlow = studentIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeTeachers(id)
    }

    private val activePeriodFlow = combine(
        studentIdFlow.flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else repository.observePeriods(id)
        },
        repository.selectedPeriodIdFlow,
    ) { periods, explicit ->
        val ordered = periods.sortedWith(compareBy<Period> { it.type.ordinal }.thenBy { it.startDate }.thenBy { it.id })
        ordered.firstOrNull { it.id == explicit }
            ?: ordered.firstOrNull { it.isCurrent }
            ?: ordered.firstOrNull()
    }.distinctUntilChanged()

    private val gradesFlow = combine(studentIdFlow, activePeriodFlow) { sid, period ->
        sid to period
    }.flatMapLatest { (sid, period) ->
        if (sid == null || period == null) flowOf(emptyList())
        else repository.observeGradesInRange(sid, period.startDate, period.endDate)
    }

    val uiState: StateFlow<TeachersUiState> = combine(
        teachersFlow,
        gradesFlow,
        activePeriodFlow,
        combine(_query, _selectedTeacherId, _isRefreshing) { a, b, c -> Triple(a, b, c) },
        preferencesStore.preferencesFlow,
    ) { teachers, grades, activePeriod, (query, selectedId, refreshing), prefs ->
        val q = query.trim().lowercase()
        val gradesBySubjectName = grades.groupBy { it.subjectName.lowercase() }

        val enriched = teachers
            .filter { t ->
                q.isEmpty() ||
                    q in t.fullName.lowercase() ||
                    t.positionName?.lowercase()?.contains(q) == true ||
                    t.subjects.any { q in it.lowercase() }
            }
            .map { teacher ->
                val matchedGrades = teacher.subjects
                    .flatMap { s -> gradesBySubjectName[s.lowercase()].orEmpty() }
                val subjectStats = teacher.subjects.map { subjName ->
                    val list = gradesBySubjectName[subjName.lowercase()].orEmpty()
                    val first = list.firstOrNull()
                    if (first == null) {
                        TeacherSubjectStat(
                            subjectId = "",
                            subjectName = subjName,
                            average = null,
                            gradesCount = 0,
                            absencesCount = 0,
                            remarksCount = 0,
                        )
                    } else {
                        TeacherSubjectStat(
                            subjectId = first.subjectId,
                            subjectName = first.subjectName,
                            average = GradeCalculator.calculateAverage(list),
                            gradesCount = list.count { it.isNumeric },
                            absencesCount = list.count { it.rawValue.equals("н", ignoreCase = true) },
                            remarksCount = list.count { it.rawValue == "!" },
                        )
                    }
                }
                TeacherItemUi(
                    teacher = teacher,
                    average = GradeCalculator.calculateAverage(matchedGrades),
                    gradesCount = matchedGrades.count { it.isNumeric },
                    absencesCount = matchedGrades.count { it.rawValue.equals("н", ignoreCase = true) },
                    remarksCount = matchedGrades.count { it.rawValue == "!" },
                    subjectStats = subjectStats,
                )
            }

        TeachersUiState(
            items = enriched,
            query = query,
            selectedTeacherId = selectedId,
            roundingThreshold = prefs.roundingThreshold,
            activePeriodId = activePeriod?.id,
            isRefreshing = refreshing,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TeachersUiState(),
    )

    init {
        viewModelScope.launch {
            studentIdFlow.collect { studentId ->
                if (studentId != null && uiState.value.items.isEmpty()) {
                    repository.syncTeachers(studentId)
                }
            }
        }
    }

    fun updateQuery(query: String) {
        _query.value = query
    }

    fun selectTeacher(teacherId: String?) {
        _selectedTeacherId.value = teacherId
    }

    fun refresh() {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId ?: return@launch
            _isRefreshing.value = true
            repository.syncTeachers(studentId)
            _isRefreshing.value = false
        }
    }
}
