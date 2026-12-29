package ru.granit.diary.core.model.entity

import java.time.LocalDate

enum class PeriodType {
    QUARTER,
    SEMESTER,
    YEAR,
}

/**
 * Учебный период (четверть, полугодие или год).
 */
data class Period(
    val id: String,
    val title: String,
    val fullTitle: String,
    val type: PeriodType,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val isCurrent: Boolean = false,
)
