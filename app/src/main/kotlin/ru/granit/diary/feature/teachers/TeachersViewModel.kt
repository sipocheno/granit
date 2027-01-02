package ru.granit.diary.feature.teachers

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
import ru.granit.diary.core.model.calculator.GradeCalculator
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.PeriodType
import ru.granit.diary.core.model.entity.Teacher
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.data.DiarySnapshots

data class TeacherPeriodTrend(
    val periodId: String,
    val periodTitle: String,
    val average: Double?,
    val gradesCount: Int,
)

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
    val periodTrends: List<TeacherPeriodTrend> = emptyList(),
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

    private val studentIdFlow = DiarySnapshots.activeStudentIdFlow(repository)

    private val teachersFlow = studentIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeTeachers(id)
    }

    private val periodSelectionFlow = DiarySnapshots.academicPeriodSelectionFlow(repository, studentIdFlow)

    private val gradesFlow = combine(studentIdFlow, periodSelectionFlow) { sid, sel ->
        sid to sel.active
    }.flatMapLatest { (sid, period) ->
        if (sid == null || period == null) flowOf(emptyList())
        else repository.observeGradesInRange(sid, period.startDate, period.endDate)
    }

    private val allPeriodGradesFlow = combine(studentIdFlow, periodSelectionFlow, _selectedTeacherId) { sid, sel, selectedId ->
        Triple(sid, sel.periods, selectedId)
    }.flatMapLatest { (sid, periods, selectedId) ->
        // Ленивая загрузка истории за весь год — только когда открыта карточка преподавателя.
        if (sid == null || selectedId == null || periods.isEmpty()) flowOf(emptyList())
        else {
            val from = periods.minOf { it.startDate }
            val to = periods.maxOf { it.endDate }
            repository.observeGradesInRange(sid, from, to)
        }
    }

    private val lessonsFlow = combine(studentIdFlow, periodSelectionFlow, _selectedTeacherId) { sid, sel, selectedId ->
        val periods = if (selectedId == null) listOfNotNull(sel.active) else sel.periods
        Triple(sid, periods.minOfOrNull { it.startDate }, periods.maxOfOrNull { it.endDate })
    }.distinctUntilChanged().flatMapLatest { (sid, from, to) ->
        if (sid == null || from == null || to == null) flowOf(emptyList())
        else repository.observeLessonsInRange(sid, from, to)
    }

    val uiState: StateFlow<TeachersUiState> = combine(
        teachersFlow,
        combine(gradesFlow, allPeriodGradesFlow, lessonsFlow) { g, allG, lessons -> Triple(g, allG, lessons) },
        periodSelectionFlow,
        combine(_query, _selectedTeacherId, _isRefreshing) { a, b, c -> Triple(a, b, c) },
        preferencesStore.preferencesFlow.map { it.roundingThreshold }.distinctUntilChanged(),
    ) { teachers, (grades, allGrades, lessons), sel, (query, selectedId, refreshing), threshold ->
        val activePeriod = sel.active
        val q = query.trim().lowercase()
        val gradesBySubjectName = grades.groupBy { it.subjectName.lowercase() }
        val nonYearPeriods = sel.periods
            .filter { it.type != PeriodType.YEAR }
            .sortedBy { it.startDate }
        val teachersByName = teachers.groupBy { it.fullName.trim().lowercase() }
        val lessonsByKey = lessons.groupBy { Triple(it.id, it.date, it.subjectId) }
        fun teacherIdForGrade(grade: Grade): String? {
            val lessonId = grade.lessonId?.takeIf { it.isNotBlank() } ?: return null
            val lesson = lessonsByKey[Triple(lessonId, grade.date, grade.subjectId)]
                ?.singleOrNull() ?: return null
            val teacherName = lesson.teacherName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
            return teachersByName[teacherName]?.singleOrNull()?.id
        }

        val gradesByTeacher = grades.groupBy(::teacherIdForGrade)
        val periodsByDate = mutableMapOf<java.time.LocalDate, List<Period>>()
        val gradesByTeacherPeriod = buildMap<Pair<String, String>, MutableList<Grade>> {
            for (grade in allGrades) {
                val teacherId = teacherIdForGrade(grade) ?: continue
                val periods = periodsByDate.getOrPut(grade.date) {
                    nonYearPeriods.filter { !grade.date.isBefore(it.startDate) && !grade.date.isAfter(it.endDate) }
                }
                for (period in periods) {
                    getOrPut(teacherId to period.id) { mutableListOf() }.add(grade)
                }
            }
        }

        val enriched = teachers
            .filter { t ->
                q.isEmpty() ||
                    q in t.fullName.lowercase() ||
                    t.positionName?.lowercase()?.contains(q) == true ||
                    t.subjects.any { q in it.lowercase() }
            }
            .map { teacher ->
                val matchedGrades = gradesByTeacher[teacher.id].orEmpty()
                val periodTrends = nonYearPeriods.mapNotNull { period ->
                    val pGrades = gradesByTeacherPeriod[teacher.id to period.id].orEmpty()
                    val count = pGrades.count { it.isNumeric }
                    if (count == 0) null else TeacherPeriodTrend(
                        periodId = period.id,
                        periodTitle = period.title,
                        average = GradeCalculator.calculateAverage(pGrades),
                        gradesCount = count,
                    )
                }
                // Статистика предмета остаётся общей, независимо от привязки оценок к преподавателю.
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
                            absencesCount = list.count { it.isAbsence },
                            remarksCount = list.count { it.isRemark },
                        )
                    }
                }
                TeacherItemUi(
                    teacher = teacher,
                    average = GradeCalculator.calculateAverage(matchedGrades),
                    gradesCount = matchedGrades.count { it.isNumeric },
                    absencesCount = matchedGrades.count { it.isAbsence },
                    remarksCount = matchedGrades.count { it.isRemark },
                    subjectStats = subjectStats,
                    periodTrends = periodTrends,
                )
            }

        TeachersUiState(
            items = enriched,
            query = query,
            selectedTeacherId = selectedId,
            roundingThreshold = threshold,
            activePeriodId = activePeriod?.id,
            isRefreshing = refreshing,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = TeachersUiState(),
        )

    init {
        viewModelScope.launch {
            studentIdFlow.collect { studentId ->
                if (studentId != null && repository.observeTeachers(studentId).firstOrNull().orEmpty().isEmpty()) {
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
            try {
                repository.syncTeachers(studentId, force = true)
            } finally {
                _isRefreshing.value = false
            }
        }
    }
}
