package ru.granit.diary.provider.spb.mapper

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import ru.granit.diary.core.model.contract.ParseDiagnostics

/**
 * Парсинг дат, времени и дефолтного расписания звонков для ответов портала СПб.
 */
internal object SpbDateParser {
    private val RU_LOCALE = Locale.forLanguageTag("ru-RU")
    private val DMY_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy", RU_LOCALE)
    private val DMY_SHORT_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yy", RU_LOCALE)
    private val ISO_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE
    private val TIME_HM = DateTimeFormatter.ofPattern("HH:mm", RU_LOCALE)
    private val TIME_HMS = DateTimeFormatter.ofPattern("HH:mm:ss", RU_LOCALE)

    fun parseDate(raw: String?): LocalDate? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().substringBefore(" ").substringBefore("T")
        return runCatching { LocalDate.parse(cleaned, DMY_FORMAT) }.getOrNull()
            ?: runCatching { LocalDate.parse(cleaned, ISO_FORMAT) }.getOrNull()
            ?: runCatching { LocalDate.parse(cleaned, DMY_SHORT_FORMAT) }.getOrNull()
            ?: run {
                ParseDiagnostics.report("SpbDateParser", "date", "UnparseableDateFormat")
                null
            }
    }

    fun parseTime(raw: String?): LocalTime? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().replace("T", " ")
        val timePart = if (" " in cleaned) cleaned.substringAfterLast(" ") else cleaned
        val parts = timePart.split(":")
        if (parts.size >= 2) {
            val h = parts[0].toIntOrNull()
            val m = parts[1].toIntOrNull()
            if (h != null && m != null && h in 0..23 && m in 0..59) {
                return LocalTime.of(h, m)
            }
        }
        return runCatching { LocalTime.parse(timePart.take(5), TIME_HM) }.getOrNull()
            ?: runCatching { LocalTime.parse(timePart.take(8), TIME_HMS) }.getOrNull()
            ?: run {
                ParseDiagnostics.report("SpbDateParser", "time", "UnparseableTimeFormat")
                null
            }
    }

    fun defaultStartTime(lessonNumber: Int): LocalTime = when (lessonNumber) {
        1 -> LocalTime.of(9, 0)
        2 -> LocalTime.of(9, 55)
        3 -> LocalTime.of(10, 55)
        4 -> LocalTime.of(11, 55)
        5 -> LocalTime.of(13, 0)
        6 -> LocalTime.of(13, 55)
        7 -> LocalTime.of(14, 50)
        else -> LocalTime.of(15, 45)
    }
}
