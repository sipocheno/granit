package ru.granit.diary.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Форматирование дат, дней недели, времени и чисел строго под локаль ru-RU.
 */
object DateFormatting {
    val RU_LOCALE: Locale = Locale.forLanguageTag("ru-RU")

    private val monthYearFormatter = DateTimeFormatter.ofPattern("LLLL", RU_LOCALE)
    private val dayMonthShortFormatter = DateTimeFormatter.ofPattern("d MMM", RU_LOCALE)
    private val dayMonthFullFormatter = DateTimeFormatter.ofPattern("d MMMM", RU_LOCALE)
    private val weekdayShortDayMonthFormatter = DateTimeFormatter.ofPattern("EE, d MMM", RU_LOCALE)
    private val weekdayShortFormatter = DateTimeFormatter.ofPattern("EE", RU_LOCALE)
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", RU_LOCALE)
    private val weekFields = WeekFields.of(RU_LOCALE)

    fun monthTitle(date: LocalDate): String =
        date.format(monthYearFormatter).replaceFirstChar { it.titlecase(RU_LOCALE) }

    fun academicWeekNumber(date: LocalDate): Int {
        val yearStart = if (date.monthValue >= 9) date.year else date.year - 1
        val sept1 = LocalDate.of(yearStart, 9, 1)
        val firstMonday = sept1.with(weekFields.dayOfWeek(), 1)
        val currentMonday = date.with(weekFields.dayOfWeek(), 1)
        val diffWeeks = ((currentMonday.toEpochDay() - firstMonday.toEpochDay()) / 7L).toInt()
        return (diffWeeks + 1).coerceAtLeast(1)
    }

    fun shortWeekday(date: LocalDate): String =
        date.format(weekdayShortFormatter)
            .replace(".", "")
            .replaceFirstChar { it.titlecase(RU_LOCALE) }

    fun dayMonthShort(date: LocalDate): String =
        date.format(dayMonthShortFormatter).replace(".", "")

    fun dayMonthFull(date: LocalDate): String = date.format(dayMonthFullFormatter)

    fun weekdayAndDate(date: LocalDate): String =
        date.format(weekdayShortDayMonthFormatter)
            .replace(".", "")
            .replaceFirstChar { it.titlecase(RU_LOCALE) }

    fun homeworkSectionHeader(date: LocalDate, today: LocalDate = AppClock.today.value): String {
        val suffix = weekdayAndDate(date)
        return when (date) {
            today -> "На сегодня · $suffix"
            today.plusDays(1) -> "На завтра · $suffix"
            today.minusDays(1) -> "На вчера · $suffix"
            else -> suffix
        }
    }

    fun formatTime(time: LocalTime?): String = time?.format(timeFormatter) ?: "—"

    fun formatMinutesOfDay(minutes: Int): String {
        val safe = minutes.coerceIn(0, 1439)
        return "%02d:%02d".format(RU_LOCALE, safe / 60, safe % 60)
    }

    fun formatEpochMillisTime(epochMillis: Long): String =
        Instant.ofEpochMilli(epochMillis)
            .atZone(ZoneId.systemDefault())
            .toLocalTime()
            .format(timeFormatter)

    fun formatAverage(value: Double): String = "%.2f".format(RU_LOCALE, value)

    fun formatFileSize(bytes: Long?): String? {
        if (bytes == null || bytes <= 0L) return null
        return when {
            bytes < 1024L -> "$bytes Б"
            bytes < 1024L * 1024L -> "${bytes / 1024L} КБ"
            else -> "%.1f МБ".format(RU_LOCALE, bytes / (1024.0 * 1024.0))
        }
    }

    fun mondayOf(date: LocalDate): LocalDate =
        date.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))

    fun nextSchoolDay(after: LocalDate, weekDays: Int): LocalDate {
        var cursor = after.plusDays(1)
        val maxDow = weekDays.coerceIn(5, 7)
        while (cursor.dayOfWeek.value > maxDow) {
            cursor = cursor.plusDays(1)
        }
        return cursor
    }
}
