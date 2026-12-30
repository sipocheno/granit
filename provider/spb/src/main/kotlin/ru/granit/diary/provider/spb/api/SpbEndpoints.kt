package ru.granit.diary.provider.spb.api

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Проверенные по HAR-дампу эндпоинты JSON API портала dnevnik2.petersburgedu.ru.
 */
object SpbEndpoints {
    private val RU_LOCALE: Locale = Locale.forLanguageTag("ru-RU")
    val PORTAL_DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy", RU_LOCALE)

    const val RELATED_STUDENTS = "/api/journal/person/related-child-list"
    const val PERIODS = "/api/group/group/get-list-period"
    const val SUBJECTS_STUDIED = "/api/journal/subject/list-studied"
    const val TEACHERS_LIST = "/api/journal/teacher/list"
    const val LESSONS_BY_DATES = "/api/journal/lesson/list-by-dates"
    const val SCHEDULE_BY_EDUCATION = "/api/journal/schedule/list-by-education"
    const val LESSONS_BY_EDUCATION = "/api/journal/lesson/list-by-education"
    const val ESTIMATES_TABLE = "/api/journal/estimate/table"
    const val FILEKIT_DOWNLOAD = "/api/filekit/file/download"

    const val PAGE_LIMIT = "100"
    const val MARKS_LIMIT = "100"

    const val ABSENCE_CODE = "30000"
    const val LATE_CODE = "30001"

    // Идентификаторы итоговых типов оценок (/api/classifier/estimate-type/list: коды 3002..3013, 5544)
    val FINAL_ESTIMATE_TYPE_IDS = listOf(
        "23", "24", "25", "26", "27", "28", "29", "30", "31", "32", "33", "34", "35",
    )
    val FINAL_ESTIMATE_TYPE_CODES = setOf(
        "3002", "3003", "3004", "3005", "3006", "3007", "3008",
        "3009", "3010", "3011", "3012", "5544", "3013",
    )
    // Годовые, экзаменационные и итоговые оценки (отдаются порталом сразу за все учебные годы)
    val YEARLY_FINAL_ESTIMATE_TYPE_IDS = listOf("32", "33", "34", "35")
    val YEARLY_FINAL_ESTIMATE_TYPE_CODES = setOf("3011", "3012", "5544", "3013")

    fun formatDate(date: LocalDate): String = date.format(PORTAL_DATE_FORMAT)
    fun formatDateTimeStart(date: LocalDate): String = "${formatDate(date)} 00:00:00"
    fun formatDateTimeEnd(date: LocalDate): String = "${formatDate(date)} 23:59:59"
}
