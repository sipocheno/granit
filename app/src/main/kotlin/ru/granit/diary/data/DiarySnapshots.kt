package ru.granit.diary.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import ru.granit.diary.core.model.entity.Period

data class ActivePeriodSelection(
    val periods: List<Period>,
    val active: Period?,
    val previous: Period?,
)

/**
 * Общие реактивные потоки-снимки, устраняющие дублирование множественных combine в ViewModel.
 */
@OptIn(ExperimentalCoroutinesApi::class)
object DiarySnapshots {

    fun activeStudentIdFlow(repository: DiaryRepository): Flow<String?> =
        repository.sessionFlow
            .map { it?.selectedStudentId }
            .distinctUntilChanged()

    fun academicPeriodSelectionFlow(
        repository: DiaryRepository,
        studentIdFlow: Flow<String?>,
    ): Flow<ActivePeriodSelection> {
        val orderedPeriodsFlow = studentIdFlow.flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else repository.observeAcademicPeriods(id)
        }.map { periods ->
            periods.sortedWith(compareBy<Period> { it.type.ordinal }.thenBy { it.startDate }.thenBy { it.id })
        }
        return combine(orderedPeriodsFlow, repository.selectedPeriodIdFlow) { ordered, explicit ->
            val active = ordered.firstOrNull { it.id == explicit }
                ?: ordered.firstOrNull { it.isCurrent }
                ?: ordered.firstOrNull()
            val prev = active?.let { current ->
                ordered
                    .filter { it.type == current.type && it.endDate.isBefore(current.startDate) }
                    .maxByOrNull { it.endDate }
            }
            ActivePeriodSelection(periods = ordered, active = active, previous = prev)
        }.distinctUntilChanged()
    }
}
