package ru.granit.diary.feature.subject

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
import kotlinx.coroutines.flow.update
import ru.granit.diary.core.model.calculator.AveragePoint
import ru.granit.diary.core.model.calculator.GradeCalculator
import ru.granit.diary.core.model.calculator.GradeSummary
import ru.granit.diary.core.model.calculator.VirtualGrade
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.DiaryRepository

data class SubjectUiState(
    val subjectName: String = "",
    val grades: List<Grade> = emptyList(),
    val excludedGradeIds: Set<String> = emptySet(),
    val weightOverrides: Map<String, Double> = emptyMap(),
    val virtualGrades: List<VirtualGrade> = emptyList(),
    val selectedWeight: Double = 1.0,
    val summary: GradeSummary = GradeCalculator.summarize(emptyList()),
    val officialFinal: FinalGrade? = null,
    val roundingThreshold: Double = 4.50,
    val chartPoints: List<AveragePoint> = emptyList(),
) {
    val hasSimulation: Boolean
        get() = excludedGradeIds.isNotEmpty() || weightOverrides.isNotEmpty() || virtualGrades.isNotEmpty()
}

@OptIn(ExperimentalCoroutinesApi::class)
class SubjectViewModel(
    private val subjectId: String,
    private val subjectName: String,
    private val periodId: String?,
    private val repository: DiaryRepository,
    preferencesStore: UserPreferencesStore,
) : ViewModel() {

    private val _excludedIds = MutableStateFlow<Set<String>>(emptySet())
    private val _weightOverrides = MutableStateFlow<Map<String, Double>>(emptyMap())
    private val _virtualGrades = MutableStateFlow<List<VirtualGrade>>(emptyList())
    private val _selectedWeight = MutableStateFlow(1.0)

    private val studentIdFlow = repository.sessionFlow
        .map { it?.selectedStudentId }
        .distinctUntilChanged()

    private val gradesFlow = studentIdFlow.flatMapLatest { studentId ->
        if (studentId == null) flowOf(emptyList())
        else if (periodId == null) repository.observeGradesForSubject(studentId, subjectId, null)
        else repository.observePeriods(studentId).flatMapLatest { periods ->
            val p = periods.firstOrNull { it.id == periodId }
            if (p != null) {
                repository.observeGradesForSubjectInRange(studentId, subjectId, p.startDate, p.endDate)
            } else {
                repository.observeGradesForSubject(studentId, subjectId, periodId)
            }
        }
    }

    private val officialFinalFlow = studentIdFlow.flatMapLatest { studentId ->
        if (studentId == null || periodId == null) flowOf(null)
        else repository.observeFinalGrades(studentId, periodId).map { list ->
            list.firstOrNull { it.subjectId == subjectId || it.subjectName.equals(subjectName, ignoreCase = true) }
        }
    }

    val uiState: StateFlow<SubjectUiState> = combine(
        gradesFlow,
        officialFinalFlow,
        combine(_excludedIds, _weightOverrides, _virtualGrades, _selectedWeight) { a, b, c, d ->
            SimulationState(a, b, c, d)
        },
        preferencesStore.preferencesFlow,
    ) { grades, officialFinal, sim, prefs ->
        val threshold = prefs.roundingThreshold
        val effectiveGrades = grades.map { grade ->
            val override = sim.weightOverrides[grade.id]
            if (override != null) grade.copy(weight = override) else grade
        }
        val summary = GradeCalculator.summarizeWeighted(
            grades = effectiveGrades,
            roundingThreshold = threshold,
            excludedGradeIds = sim.excludedIds,
            virtualGrades = sim.virtualGrades,
        )
        SubjectUiState(
            subjectName = subjectName,
            grades = effectiveGrades.sortedByDescending { it.date },
            excludedGradeIds = sim.excludedIds,
            weightOverrides = sim.weightOverrides,
            virtualGrades = sim.virtualGrades,
            selectedWeight = sim.selectedWeight,
            summary = summary,
            officialFinal = officialFinal,
            roundingThreshold = threshold,
            chartPoints = GradeCalculator.runningAverages(
                effectiveGrades.filter { it.id !in sim.excludedIds },
            ),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SubjectUiState(subjectName = subjectName),
    )

    fun selectWeight(weight: Double) {
        _selectedWeight.value = weight
    }

    fun toggleExcludeRealGrade(gradeId: String) {
        _excludedIds.update { current ->
            if (gradeId in current) current - gradeId else current + gradeId
        }
    }

    fun cycleRealGradeWeight(gradeId: String) {
        val currentGrade = uiState.value.grades.firstOrNull { it.id == gradeId } ?: return
        val next = when {
            currentGrade.weight < 1.25 -> 1.5
            currentGrade.weight < 1.75 -> 2.0
            currentGrade.weight < 2.5 -> 3.0
            else -> 1.0
        }
        _weightOverrides.update { it + (gradeId to next) }
    }

    fun addVirtualGrade(value: Int) {
        if (value !in 2..5) return
        val w = _selectedWeight.value
        _virtualGrades.update { it + VirtualGrade(value = value, weight = w) }
    }

    fun removeVirtualGradeAt(index: Int) {
        _virtualGrades.update { list ->
            if (index in list.indices) list.toMutableList().apply { removeAt(index) } else list
        }
    }

    fun resetSimulation() {
        _excludedIds.value = emptySet()
        _weightOverrides.value = emptyMap()
        _virtualGrades.value = emptyList()
    }
}

private data class SimulationState(
    val excludedIds: Set<String>,
    val weightOverrides: Map<String, Double>,
    val virtualGrades: List<VirtualGrade>,
    val selectedWeight: Double,
)
