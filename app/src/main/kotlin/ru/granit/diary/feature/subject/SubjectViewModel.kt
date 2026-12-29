package ru.granit.diary.feature.subject

import android.content.Context
import androidx.core.content.edit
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
import kotlinx.coroutines.launch
import ru.granit.diary.core.model.calculator.AveragePoint
import ru.granit.diary.core.model.calculator.GradeCalculator
import ru.granit.diary.core.model.calculator.GradeSummary
import ru.granit.diary.core.model.calculator.VirtualGrade
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.DiaryRepository

data class SubjectUiState(
    val subjectId: String = "",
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
    val targetGrade: Int? = null,
    val neededForTargetFives: Int? = null,
    val neededForTargetFours: Int? = null,
    val recommendedWorkType: String? = null,
) {
    val hasSimulation: Boolean
        get() = excludedGradeIds.isNotEmpty() || virtualGrades.isNotEmpty()
}

@OptIn(ExperimentalCoroutinesApi::class)
class SubjectViewModel(
    private val appContext: Context,
    private val subjectId: String,
    private val subjectName: String,
    private val periodId: String?,
    private val repository: DiaryRepository,
    private val preferencesStore: UserPreferencesStore,
) : ViewModel() {

    private val draftPrefs by lazy {
        appContext.getSharedPreferences(DRAFT_PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val draftKey get() = "draft_${subjectId}_${periodId ?: "all"}"

    private val _excludedIds = MutableStateFlow<Set<String>>(emptySet())
    private val _virtualGrades = MutableStateFlow(loadDraftVirtualGrades())
    private val _selectedWeight = MutableStateFlow(1.0)

    private fun loadDraftVirtualGrades(): List<VirtualGrade> {
        val raw = draftPrefs.getString(draftKey, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(",").mapNotNull { token ->
            val parts = token.split(":")
            val v = parts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
            val w = parts.getOrNull(1)?.toDoubleOrNull() ?: 1.0
            if (v in 2..5 && w > 0.0) VirtualGrade(value = v, weight = w) else null
        }
    }

    private fun saveDraftVirtualGrades(list: List<VirtualGrade>) {
        if (list.isEmpty()) {
            draftPrefs.edit { remove(draftKey) }
        } else {
            val encoded = list.joinToString(",") { "${it.value}:${it.weight}" }
            draftPrefs.edit { putString(draftKey, encoded) }
        }
    }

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
        repository.observeGradeWeightOverrides(),
        combine(_excludedIds, _virtualGrades, _selectedWeight) { a, b, c -> Triple(a, b, c) },
        preferencesStore.preferencesFlow,
    ) { grades, officialFinal, overrides, (excluded, virtual, selectedWeight), prefs ->
        val threshold = prefs.roundingThreshold
        val summary = GradeCalculator.summarizeWeighted(
            grades = grades,
            roundingThreshold = threshold,
            excludedGradeIds = excluded,
            virtualGrades = virtual,
        )
        val targetGrade = prefs.subjectTargets[subjectId]
        var wSum = 0.0
        var tWeight = 0.0
        grades.forEach { g ->
            if (g.id !in excluded && g.isNumeric) {
                val w = g.weight.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
                wSum += (g.value ?: 0) * w
                tWeight += w
            }
        }
        virtual.forEach { v ->
            val w = v.weight.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
            wSum += v.value * w
            tWeight += w
        }
        val neededTarget5 = targetGrade?.let { GradeCalculator.calculateNeeded(wSum, tWeight, it, 5, threshold) }
        val neededTarget4 = targetGrade?.let { GradeCalculator.calculateNeeded(wSum, tWeight, it, 4, threshold) }
        val recommendedType = prefs.workTypeWeights.maxByOrNull { it.value }?.key
            ?.replaceFirstChar { it.titlecase(ru.granit.diary.data.DateFormatting.RU_LOCALE) }
        SubjectUiState(
            subjectId = subjectId,
            subjectName = subjectName,
            grades = grades.sortedByDescending { it.date },
            excludedGradeIds = excluded,
            weightOverrides = overrides,
            virtualGrades = virtual,
            selectedWeight = selectedWeight,
            summary = summary,
            officialFinal = officialFinal,
            roundingThreshold = threshold,
            chartPoints = GradeCalculator.runningAverages(
                grades.filter { it.id !in excluded },
            ),
            targetGrade = targetGrade,
            neededForTargetFives = neededTarget5,
            neededForTargetFours = neededTarget4,
            recommendedWorkType = recommendedType,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SubjectUiState(subjectId = subjectId, subjectName = subjectName),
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
        viewModelScope.launch {
            repository.setGradeWeightOverride(gradeId, next)
        }
    }

    fun addVirtualGrade(value: Int) {
        if (value !in 2..5) return
        val w = _selectedWeight.value
        _virtualGrades.update { current ->
            (current + VirtualGrade(value = value, weight = w)).also(::saveDraftVirtualGrades)
        }
    }

    fun removeVirtualGradeAt(index: Int) {
        _virtualGrades.update { list ->
            val updated = if (index in list.indices) list.toMutableList().apply { removeAt(index) } else list
            saveDraftVirtualGrades(updated)
            updated
        }
    }

    fun resetSimulation() {
        _excludedIds.value = emptySet()
        _virtualGrades.value = emptyList()
        saveDraftVirtualGrades(emptyList())
    }

    fun setTargetGrade(target: Int?) {
        viewModelScope.launch {
            preferencesStore.setSubjectTarget(subjectId, target)
        }
    }

    private companion object {
        const val DRAFT_PREFS_NAME = "granit_calc_drafts"
    }
}
