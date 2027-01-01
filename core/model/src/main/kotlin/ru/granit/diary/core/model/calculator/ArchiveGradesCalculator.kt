package ru.granit.diary.core.model.calculator

import java.time.LocalDate
import java.util.Locale
import ru.granit.diary.core.model.entity.FinalGrade
import ru.granit.diary.core.model.entity.Grade
import ru.granit.diary.core.model.entity.Period
import ru.granit.diary.core.model.entity.PeriodType

/**
 * Сгруппированные итоговые оценки по предмету за архивный учебный год.
 */
data class ArchiveSubjectRow(
    val subjectId: String,
    val subjectName: String,
    val finals: List<FinalGrade>,
)

/**
 * Чистая доменная логика для работы с архивными учебными годами и годовыми итогами.
 */
object ArchiveGradesCalculator {
    private val RU_LOCALE: Locale = Locale.forLanguageTag("ru-RU")

    fun academicYearStartOf(date: LocalDate): Int =
        if (date.monthValue >= 9) date.year else date.year - 1

    fun parseArchiveYearFromPeriodId(periodId: String): Int? {
        if (!periodId.startsWith("arch_")) return null
        return periodId.removePrefix("arch_").substringBefore("_").toIntOrNull()
    }

    fun realPeriodsForYear(allPeriods: List<Period>, yearStart: Int): List<Period> =
        allPeriods.filter { academicYearStartOf(it.startDate) == yearStart }

    /**
     * Формирует синтетические четверти и годовой период, если портал не вернул
     * список периодов для архивного года, но годовые итоги уже загружены.
     */
    fun buildArchivePeriods(yearStart: Int): List<Period> {
        val label = "$yearStart/${yearStart + 1}"
        val q1 = Period("arch_${yearStart}_q1", "1 четв.", "1 четв. $label", PeriodType.QUARTER, LocalDate.of(yearStart, 9, 1), LocalDate.of(yearStart, 10, 31))
        val q2 = Period("arch_${yearStart}_q2", "2 четв.", "2 четв. $label", PeriodType.QUARTER, LocalDate.of(yearStart, 11, 1), LocalDate.of(yearStart, 12, 31))
        val q3 = Period("arch_${yearStart}_q3", "3 четв.", "3 четв. $label", PeriodType.QUARTER, LocalDate.of(yearStart + 1, 1, 1), LocalDate.of(yearStart + 1, 3, 31))
        val q4 = Period("arch_${yearStart}_q4", "4 четв.", "4 четв. $label", PeriodType.QUARTER, LocalDate.of(yearStart + 1, 4, 1), LocalDate.of(yearStart + 1, 5, 31))
        val yr = Period("arch_${yearStart}_year", "Год", "Архив $label", PeriodType.YEAR, q1.startDate, q4.endDate)
        return listOf(q1, q2, q3, q4, yr)
    }

    fun availableArchiveYears(
        periods: List<Period>,
        allFinals: List<FinalGrade>,
        currentYearStart: Int,
    ): List<Int> = buildSet {
        periods.forEach { add(academicYearStartOf(it.startDate)) }
        allFinals.forEach { fg ->
            val ys = parseArchiveYearFromPeriodId(fg.periodId)
                ?: fg.date?.let(::academicYearStartOf)
            if (ys != null) add(ys)
        }
    }.filter { it < currentYearStart }.sortedDescending()

    fun finalsForYear(allFinals: List<FinalGrade>, yearStart: Int): List<FinalGrade> =
        allFinals.filter { fg ->
            val ys = parseArchiveYearFromPeriodId(fg.periodId)
                ?: fg.date?.let(::academicYearStartOf)
            ys == yearStart
        }

    /** Без ID связываем имя с предметом, только если оно однозначно. */
    fun subjectKeys(finals: List<FinalGrade>): Map<FinalGrade, String> {
        val idsByName = finals
            .filter { it.subjectId.isNotBlank() }
            .groupBy { normalizeSubjectKey(it.subjectName) }
            .mapValues { (_, grades) -> grades.map { it.subjectId }.distinct().singleOrNull() }
        return finals.associateWith { grade ->
            val name = normalizeSubjectKey(grade.subjectName)
            val id = grade.subjectId.takeIf { it.isNotBlank() } ?: idsByName[name]
            if (id == null) "name:$name" else "id:$id"
        }
    }

    fun buildArchiveRows(
        yearFinals: List<FinalGrade>,
        query: String = "",
    ): List<ArchiveSubjectRow> {
        val q = query.trim().lowercase(RU_LOCALE)
        val keys = subjectKeys(yearFinals)
        return yearFinals
            .groupBy { keys.getValue(it) }
            .values
            .map { list ->
                val displayName = list
                    .sortedByDescending { it.date != null }
                    .first()
                    .subjectName
                val sorted = list
                    .sortedWith(
                        compareBy<FinalGrade> {
                            estimateTypeOrder(it.estimateTypeCode)
                        }.thenByDescending { it.date != null },
                    )
                    .distinctBy { it.estimateTypeCode ?: it.estimateTypeName.orEmpty().trim().lowercase(RU_LOCALE) }
                ArchiveSubjectRow(
                    subjectId = list.firstOrNull { it.subjectId.isNotBlank() }?.subjectId.orEmpty(),
                    subjectName = displayName,
                    finals = sorted,
                )
            }
            .filter { q.isEmpty() || q in it.subjectName.lowercase(RU_LOCALE) }
            .sortedBy { it.subjectName.lowercase(RU_LOCALE) }
    }

    fun finalsAsGrades(yearFinals: List<FinalGrade>, fallbackYearStart: Int): List<Grade> =
        yearFinals.mapNotNull { fg ->
            val v = fg.value ?: return@mapNotNull null
            Grade(
                id = "${fg.periodId}_${fg.subjectId}_${fg.estimateTypeCode.orEmpty()}",
                subjectId = fg.subjectId,
                subjectName = fg.subjectName,
                date = fg.date ?: LocalDate.of(fallbackYearStart + 1, 5, 31),
                value = v,
                rawValue = fg.rawValue,
                periodId = fg.periodId,
                isAttendanceMark = false,
            )
        }

    private fun normalizeSubjectKey(subjectName: String): String =
        subjectName.trim().lowercase(RU_LOCALE).replace(Regex("\\s+"), " ")

    private fun estimateTypeOrder(code: String?): Int = when (code) {
        "3011" -> 0 // Годовая
        "3012", "5544" -> 1 // Экзамен
        "3013" -> 2 // Итоговая
        else -> 3
    }
}
