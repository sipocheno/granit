package ru.granit.diary.core.model.entity

import java.time.LocalDate

enum class PeriodType {
    QUARTER,
    SEMESTER,
    YEAR,
    VACATION,
}

/**
 * Учебный период (четверть, полугодие, год или каникулы).
 */
data class Period(
    val id: String,
    val title: String,
    val fullTitle: String,
    val type: PeriodType,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val isCurrent: Boolean = false,
) {
    val isVacation: Boolean get() = type == PeriodType.VACATION
}
