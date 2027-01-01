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
    private val safeUid = Regex("[a-zA-Z0-9._-]+")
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
                if (lesson.startTime == null || lesson.endTime == null) continue
                val dtStart = LocalDateTime.of(lesson.date, lesson.startTime).format(ICS_DT_FORMAT)
                val dtEnd = LocalDateTime.of(lesson.date, lesson.endTime).format(ICS_DT_FORMAT)
                val summary = "${lesson.number}. ${lesson.subjectName}"
                val descParts = buildList {
                    lesson.teacherName?.let { add("Учитель: $it") }
                    lesson.topic?.let { add("Тема: $it") }
                    lesson.homework?.takeIf { it.isMeaningful }?.let { add("ДЗ: ${it.text}") }
                }
                appendLine("BEGIN:VEVENT")
                val uid = if (lesson.id.matches(safeUid)) lesson.id else {
                    "~" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(lesson.id.toByteArray())
                }
                appendLine("UID:$uid@granit.diary")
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
        }.lineSequence().filter { it.isNotEmpty() }.joinToString("\r\n", postfix = "\r\n", transform = ::foldLine)
    }

    fun exportToFile(context: Context, lessons: List<Lesson>, studentName: String?): ExportedFile {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "granit_schedule_${AppClock.today.value}_${java.util.UUID.randomUUID()}.ics")
        file.writeText(buildIcsContent(lessons, studentName), Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, ExportManager.authority(context), file)
        return ExportManager.exportedFromUri(file, uri, "text/calendar", "Расписание (.ics)")
    }

    private fun foldLine(line: String): String = buildString {
        var bytes = 0
        var index = 0
        while (index < line.length) {
            val codePoint = line.codePointAt(index)
            val size = when {
                codePoint <= 0x7f -> 1
                codePoint <= 0x7ff -> 2
                codePoint <= 0xffff -> 3
                else -> 4
            }
            if (bytes + size > 75) {
                append("\r\n ")
                bytes = 1
            }
            appendCodePoint(codePoint)
            index += Character.charCount(codePoint)
            bytes += size
        }
    }

    private fun escapeIcs(raw: String): String = raw
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace("\\", "\\\\")
        .replace(";", "\\;")
        .replace(",", "\\,")
        .replace("\n", "\\n")
}
