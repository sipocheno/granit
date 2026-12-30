package ru.granit.diary.data

import android.content.Context
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import ru.granit.diary.core.model.calculator.ImportantWorkDetector
import ru.granit.diary.core.model.entity.Lesson

/**
 * Экспорт расписания уроков в стандартный формат iCalendar (`.ics`).
 */
object IcsExporter {
    private const val ICS_TZ = "Europe/Moscow"
    private val ICS_DT_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val ICS_UTC_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")

    fun buildIcsContent(lessons: List<Lesson>, studentName: String? = null): String {
        val nowStamp = LocalDateTime.now(ZoneId.of("UTC")).format(ICS_UTC_FORMAT)
        return buildString {
            appendLine("BEGIN:VCALENDAR")
            appendLine("VERSION:2.0")
            appendLine("PRODID:-//Granit Diary//ru.granit.diary//RU")
            appendLine("CALSCALE:GREGORIAN")
            appendLine("METHOD:PUBLISH")
            val calName = if (!studentName.isNullOrBlank()) "Гранит — $studentName" else "Гранит — Расписание"
            appendLine("X-WR-CALNAME:${escapeIcs(calName)}")
            appendLine("X-WR-TIMEZONE:$ICS_TZ")
            for (lesson in lessons.sortedWith(compareBy<Lesson> { it.date }.thenBy { it.startTime })) {
                val dtStart = LocalDateTime.of(lesson.date, lesson.startTime).format(ICS_DT_FORMAT)
                val dtEnd = LocalDateTime.of(lesson.date, lesson.endTime).format(ICS_DT_FORMAT)
                val summary = "${lesson.number}. ${lesson.subjectName}"
                val descParts = buildList {
                    lesson.teacherName?.let { add("Учитель: $it") }
                    lesson.topic?.let { add("Тема: $it") }
                    lesson.homework?.takeIf { it.isMeaningful }?.let { add("ДЗ: ${it.text}") }
                }
                appendLine("BEGIN:VEVENT")
                appendLine("UID:${lesson.id}@granit.diary")
                appendLine("DTSTAMP:$nowStamp")
                appendLine("DTSTART;TZID=$ICS_TZ:$dtStart")
                appendLine("DTEND;TZID=$ICS_TZ:$dtEnd")
                appendLine("SUMMARY:${escapeIcs(summary)}")
                lesson.room?.takeIf { it.isNotBlank() }?.let {
                    appendLine("LOCATION:${escapeIcs("Каб. $it")}")
                }
                if (descParts.isNotEmpty()) {
                    appendLine("DESCRIPTION:${escapeIcs(descParts.joinToString("\n"))}")
                }
                val importantLabel = ImportantWorkDetector.detectForLesson(lesson)
                if (importantLabel != null) {
                    appendLine("BEGIN:VALARM")
                    appendLine("ACTION:DISPLAY")
                    appendLine("TRIGGER:-P1D")
                    appendLine("DESCRIPTION:${escapeIcs("$importantLabel: ${lesson.subjectName}")}")
                    appendLine("END:VALARM")
                }
                appendLine("END:VEVENT")
            }
            appendLine("END:VCALENDAR")
        }
    }

    fun exportToFile(context: Context, lessons: List<Lesson>, studentName: String?): ExportedFile {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "granit_schedule_${AppClock.today.value}.ics")
        file.writeText(buildIcsContent(lessons, studentName), Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, ExportManager.authority(context), file)
        return ExportManager.exportedFromUri(file, uri, "text/calendar", "Расписание (.ics)")
    }

    private fun escapeIcs(raw: String): String = raw
        .replace("\\", "\\\\")
        .replace(";", "\\;")
        .replace(",", "\\,")
        .replace("\n", "\\n")
}
