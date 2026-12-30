package ru.granit.diary.feature.subject

import android.content.Context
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.granit.diary.core.model.calculator.AveragePoint
import ru.granit.diary.core.model.calculator.GradeCalculator
import ru.granit.diary.core.model.calculator.GradeSummary
import ru.granit.diary.core.model.calculator.VirtualGrade
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.storage.prefs.AppStateStore
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.DiaryRepository

data class SubjectFinalTrendItem(
    val periodId: String,
    val label: String,
    val finalGrade: FinalGrade,
)

data class SubjectUiState(
    val subjectId: String = "",
    val subjectName: String = "",
    val grades: List<Grade> = emptyList(),
    val excludedGradeIds: Set<String> = emptySet(),
    val weightOverrides: Map<String, Double> = emptyMap(),
    val gradeNotes: Map<String, String> = emptyMap(),
    val virtualGrades: List<VirtualGrade> = emptyList(),
    val selectedWeight: Double = 1.0,
    val summary: GradeSummary = GradeCalculator.summarize(emptyList()),
    val officialFinal: FinalGrade? = null,
    val finalHistory: List<SubjectFinalTrendItem> = emptyList(),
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
    @Suppress("unused") private val appContext: Context,
    private val subjectId: String,
    private val subjectName: String,
    private val periodId: String?,
    private val repository: DiaryRepository,
    private val preferencesStore: UserPreferencesStore,
    private val appStateStore: AppStateStore,
) : ViewModel() {

    private var activeDraftKey: String = "${subjectId}_${periodId ?: "all"}"

    private val _excludedIds = MutableStateFlow<Set<String>>(emptySet())
    private val _virtualGrades = MutableStateFlow<List<VirtualGrade>>(emptyList())
    private val _selectedWeight = MutableStateFlow(1.0)

    private fun parseDraftVirtualGrades(raw: String?): List<VirtualGrade> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(",").mapNotNull { token ->
            val parts = token.split(":")
            val v = parts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
            val w = parts.getOrNull(1)?.toDoubleOrNull() ?: 1.0
            if (v in 1..5 && w > 0.0) VirtualGrade(value = v, weight = w) else null
        }
    }

    private fun saveDraftVirtualGrades(list: List<VirtualGrade>) {
        val key = activeDraftKey
        val encoded = if (list.isEmpty()) null else list.joinToString(",") { "${it.value}:${it.weight}" }
        viewModelScope.launch {
            appStateStore.setCalculatorDraft(key, encoded)
        }
    }

    private val studentIdFlow = repository.sessionFlow
        .map { it?.selectedStudentId }
        .distinctUntilChanged()

    init {
        viewModelScope.launch {
            studentIdFlow.collect { studentId ->
                val newKey = "${studentId ?: "default"}_${subjectId}_${periodId ?: "all"}"
                activeDraftKey = newKey
                val saved = appStateStore.getCalculatorDraft(newKey)
                _virtualGrades.value = parseDraftVirtualGrades(saved)
            }
        }
    }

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
            list
                .filter { it.subjectId == subjectId || it.subjectName.equals(subjectName, ignoreCase = true) }
                .minByOrNull {
                    when (it.estimateTypeCode) {
                        "3013" -> 0 // Итоговая
                        "3012", "5544" -> 1 // Экзамен
                        "3011" -> 2 // Годовая
                        else -> 3
                    }
                }
        }
    }

    private val finalHistoryFlow = studentIdFlow.flatMapLatest { studentId ->
        if (studentId == null) flowOf(emptyList())
        else combine(
            repository.observeAllFinalGrades(studentId),
            repository.observePeriods(studentId),
        ) { allFinals, periods ->
            val periodById = periods.associateBy { it.id }
            val normName = subjectName.trim().lowercase(ru.granit.diary.data.DateFormatting.RU_LOCALE)
            allFinals
                .filter {
                    it.subjectId == subjectId ||
                        it.subjectName.trim().lowercase(ru.granit.diary.data.DateFormatting.RU_LOCALE) == normName
                }
                .distinctBy { Triple(it.periodId, it.estimateTypeCode.orEmpty(), it.rawValue) }
                .map { fg ->
                    val period = periodById[fg.periodId]
                    val archYear = ru.granit.diary.core.model.calculator.ArchiveGradesCalculator.parseArchiveYearFromPeriodId(fg.periodId)
                    val label = when {
                        period != null -> period.title
                        archYear != null -> when (fg.estimateTypeCode) {
                            "3012" -> "Экз $archYear/${(archYear + 1) % 100}"
                            "3013" -> "Итог $archYear/${(archYear + 1) % 100}"
                            else -> "$archYear/${(archYear + 1) % 100}"
                        }
                        else -> fg.estimateTypeName?.take(10) ?: "Итог"
                    }
                    val sortKey = period?.startDate
                        ?: fg.date
                        ?: archYear?.let { java.time.LocalDate.of(it + 1, 5, 31) }
                        ?: java.time.LocalDate.MIN
                    Triple(sortKey, fg.estimateTypeCode.orEmpty(), SubjectFinalTrendItem(fg.periodId, label, fg))
                }
                .sortedWith(compareBy({ it.first }, { it.second }))
                .map { it.third }
        }
    }

    val uiState: StateFlow<SubjectUiState> = combine(
        gradesFlow,
        combine(officialFinalFlow, finalHistoryFlow) { a, b -> a to b },
        combine(repository.observeGradeWeightOverrides(), repository.observeGradeNotes()) { w, n -> w to n },
        combine(_excludedIds, _virtualGrades, _selectedWeight) { a, b, c -> Triple(a, b, c) },
        preferencesStore.preferencesFlow,
    ) { grades, (officialFinal, finalHistory), (overrides, gradeNotes), (excluded, virtual, selectedWeight), prefs ->
        val threshold = prefs.roundingThreshold
        val summary = GradeCalculator.summarizeWeighted(
            grades = grades,
            roundingThreshold = threshold,
            excludedGradeIds = excluded,
            virtualGrades = virtual,
        )
        val targetGrade = prefs.subjectTargets[subjectId]
        val (wSum, tWeight) = GradeCalculator.accumulateWeighted(grades, excluded, virtual)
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
            gradeNotes = gradeNotes,
            virtualGrades = virtual,
            selectedWeight = selectedWeight,
            summary = summary,
            officialFinal = officialFinal,
            finalHistory = finalHistory,
            roundingThreshold = threshold,
            chartPoints = GradeCalculator.runningAverages(
                grades.filter { it.id !in excluded },
            ),
            targetGrade = targetGrade,
            neededForTargetFives = neededTarget5,
            neededForTargetFours = neededTarget4,
            recommendedWorkType = recommendedType,
        )
    }.flowOn(Dispatchers.Default).stateIn(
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

    fun setGradesWeightBulk(gradeIds: Set<String>, weight: Double) {
        if (gradeIds.isEmpty()) return
        viewModelScope.launch {
            gradeIds.forEach { id ->
                repository.setGradeWeightOverride(id, weight)
            }
        }
    }

    fun saveGradeNote(gradeId: String, text: String) {
        viewModelScope.launch {
            repository.saveGradeNote(gradeId, text)
        }
    }

    fun addVirtualGrade(value: Int) {
        if (value !in 1..5) return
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
}
