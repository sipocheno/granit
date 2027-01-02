package ru.granit.diary.feature.settings

import android.content.Context
import android.graphics.Bitmap
import java.time.DayOfWeek
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import ru.granit.diary.core.model.calculator.GradeCalculator
import ru.granit.diary.core.model.calculator.GradeSummary
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.AppClock
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.data.ExportManager
import ru.granit.diary.data.ExportedFile
import ru.granit.diary.data.NotesMarkdownExporter
import ru.granit.diary.data.PdfSubjectRow
import ru.granit.diary.data.SchedulePdfExporter
import ru.granit.diary.data.WallpaperOptions

internal data class GradeExportData(
    val periodTitle: String,
    val roundingThreshold: Double,
    val summary: GradeSummary,
    val rows: List<PdfSubjectRow>,
)

/**
 * Координатор экспорта расписания (PDF, обои, `.ics`) и заметок в Markdown.
 */
internal class ExportCoordinator(
    private val appContext: Context,
    private val repository: DiaryRepository,
    private val preferencesStore: UserPreferencesStore,
) {
    suspend fun loadGradeExportRows(
        studentId: String,
        includeGradesText: Boolean,
    ): GradeExportData? {
        val prefs = preferencesStore.getPreferences()
        val periods = repository.observeAcademicPeriods(studentId).firstOrNull().orEmpty()
        val explicit = repository.selectedPeriodIdFlow.value
        val active = periods.firstOrNull { it.id == explicit }
            ?: periods.firstOrNull { it.isCurrent }
            ?: periods.firstOrNull()
            ?: return null
        val grades = repository.observeGradesInRange(studentId, active.startDate, active.endDate)
            .firstOrNull().orEmpty()
        if (grades.isEmpty()) return null
        val summary = GradeCalculator.summarize(grades, prefs.roundingThreshold)
        val rows = grades
            .groupBy { it.subjectId }
            .values
            .map { list ->
                val subjName = list.first().subjectName
                val s = GradeCalculator.summarize(list, prefs.roundingThreshold)
                val gText = if (includeGradesText) {
                    list.filter { it.isNumeric }
                        .sortedBy { it.date }
                        .joinToString(" ") { it.rawValue }
                } else {
                    ""
                }
                PdfSubjectRow(subjName, s.average, s.projectedFinal, gText)
            }
            .sortedBy { it.subjectName }
        return GradeExportData(
            periodTitle = active.fullTitle,
            roundingThreshold = prefs.roundingThreshold,
            summary = summary,
            rows = rows,
        )
    }

    suspend fun loadWeekLessonsForExport(
        studentId: String,
        useNextWeek: Boolean,
    ): Pair<LinkedHashMap<LocalDate, List<Lesson>>, String>? {
        val prefs = preferencesStore.getPreferences()
        val today = AppClock.today.value
        val baseMonday = DateFormatting.mondayOf(today).let { m ->
            if (today.dayOfWeek == DayOfWeek.SUNDAY) m.plusWeeks(1) else m
        }
        val monday = if (useNextWeek) baseMonday.plusWeeks(1) else baseMonday
        val sunday = monday.plusDays(6)
        val lessons = repository.getLessonsInRange(studentId, monday, sunday)
        if (lessons.isEmpty()) return null
        val saturday = monday.plusDays(5)
        val hasSaturdayLessons = lessons.any { it.date == saturday }
        val hasSundayLessons = lessons.any { it.date == sunday }
        val daysCount = when {
            prefs.showSunday || hasSundayLessons -> 7
            prefs.weekDays == 6 || hasSaturdayLessons -> 6
            else -> 5
        }
        val byDate = linkedMapOf<LocalDate, List<Lesson>>()
        for (i in 0 until daysCount) {
            val d = monday.plusDays(i.toLong())
            byDate[d] = lessons.filter { it.date == d }.sortedBy { it.number }
        }
        val label = "${DateFormatting.dayMonthShort(monday)} – ${DateFormatting.dayMonthShort(monday.plusDays((daysCount - 1).toLong()))}"
        return byDate to label
    }

    suspend fun renderWallpaperPreview(
        studentId: String,
        studentName: String,
        options: WallpaperOptions,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val (byDate, weekLabel) = loadWeekLessonsForExport(studentId, options.useNextWeek)
            ?: return@withContext null
        ExportManager.renderScheduleWallpaperBitmap(
            lessonsByDate = byDate,
            studentName = studentName,
            weekLabel = weekLabel,
            options = options,
        )
    }

    suspend fun exportSchedulePdf(studentId: String, studentName: String): ExportedFile? =
        withContext(Dispatchers.IO) {
            val (byDate, weekLabel) = loadWeekLessonsForExport(studentId, useNextWeek = false)
                ?: return@withContext null
            SchedulePdfExporter.exportToFile(appContext, byDate, studentName, weekLabel)
        }

    suspend fun exportScheduleIcs(studentId: String, studentName: String): ExportedFile? =
        withContext(Dispatchers.IO) {
            val monday = DateFormatting.mondayOf(AppClock.today.value)
            val lessons = repository.getLessonsInRange(studentId, monday.minusWeeks(1), monday.plusWeeks(2).plusDays(6))
            if (lessons.isEmpty()) return@withContext null
            ExportManager.exportScheduleToIcs(appContext, lessons, studentName)
        }

    suspend fun exportNotesMarkdown(): ExportedFile = withContext(Dispatchers.IO) {
        val studentId = requireNotNull(repository.getSession()?.selectedStudentId)
        val notes = repository.getLessonNotesForStudent(studentId)
        NotesMarkdownExporter.exportToFile(appContext, notes)
    }
}
