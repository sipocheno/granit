package ru.granit.diary.core.model.calculator

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.PeriodType

data class AcademicCalendarSnapshot(
    val yearStart: LocalDate,
    val yearEnd: LocalDate,
    val yearProgress: Float,
    val currentAcademicPeriod: Period?,
    val daysUntilPeriodEnd: Int?,
    val nextVacation: Period?,
    val daysUntilVacation: Int?,
    val activeVacation: Period?,
    val vacations: List<Period>,
    val quartersOrSemesters: List<Period>,
)

/**
 * Расчёт шкалы учебного года, обратного отсчёта до конца периода и ближайших каникул.
 */
object AcademicCalendarCalculator {

    fun compute(
        periods: List<Period>,
        today: LocalDate = LocalDate.now(),
    ): AcademicCalendarSnapshot? {
        if (periods.isEmpty()) return null
        val vacations = periods
            .filter { it.type == PeriodType.VACATION }
            .sortedBy { it.startDate }
        val academic = periods
            .filter { it.type != PeriodType.VACATION }
            .sortedWith(compareBy<Period> { it.type.ordinal }.thenBy { it.startDate })

        val yearPeriod = academic.firstOrNull { it.type == PeriodType.YEAR }
        val subYear = academic
            .filter { it.type == PeriodType.QUARTER }
            .ifEmpty { academic.filter { it.type == PeriodType.SEMESTER } }
            .sortedBy { it.startDate }

        val yearStart = yearPeriod?.startDate
            ?: academic.minOfOrNull { it.startDate }
            ?: vacations.minOfOrNull { it.startDate }
            ?: return null
        val yearEnd = yearPeriod?.endDate
            ?: academic.maxOfOrNull { it.endDate }
            ?: vacations.maxOfOrNull { it.endDate }
            ?: return null

        val totalDays = ChronoUnit.DAYS.between(yearStart, yearEnd).coerceAtLeast(1L)
        val elapsedDays = ChronoUnit.DAYS.between(yearStart, today).coerceIn(0L, totalDays)
        val yearProgress = (elapsedDays.toFloat() / totalDays.toFloat()).coerceIn(0f, 1f)

        val currentAcademic = academic.firstOrNull { it.isCurrent }
            ?: subYear.firstOrNull { !today.isBefore(it.startDate) && !today.isAfter(it.endDate) }
            ?: subYear.firstOrNull { it.startDate.isAfter(today) }

        val activeVacation = vacations.firstOrNull { !today.isBefore(it.startDate) && !today.isAfter(it.endDate) }
        val nextVacation = vacations.firstOrNull { it.startDate.isAfter(today) }
        val daysUntilVacation = nextVacation?.let { v ->
            ChronoUnit.DAYS.between(today, v.startDate).toInt().coerceAtLeast(0)
        }

        val effectivePeriodEnd = currentAcademic?.let { p ->
            when {
                activeVacation != null && p.type != PeriodType.YEAR && !activeVacation.endDate.isBefore(p.endDate) ->
                    activeVacation.startDate.minusDays(1)
                nextVacation != null && p.type != PeriodType.YEAR &&
                    !nextVacation.startDate.isBefore(p.startDate) && !nextVacation.startDate.isAfter(p.endDate) ->
                    nextVacation.startDate.minusDays(1)
                else -> p.endDate
            }
        }
        val daysUntilPeriodEnd = effectivePeriodEnd?.let { end ->
            ChronoUnit.DAYS.between(today, end).toInt().coerceAtLeast(0)
        }

        return AcademicCalendarSnapshot(
            yearStart = yearStart,
            yearEnd = yearEnd,
            yearProgress = yearProgress,
            currentAcademicPeriod = currentAcademic,
            daysUntilPeriodEnd = daysUntilPeriodEnd,
            nextVacation = nextVacation,
            daysUntilVacation = daysUntilVacation,
            activeVacation = activeVacation,
            vacations = vacations,
            quartersOrSemesters = subYear,
        )
    }
}
