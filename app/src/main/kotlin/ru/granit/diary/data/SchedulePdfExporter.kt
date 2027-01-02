package ru.granit.diary.data

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import ru.granit.diary.core.model.entity.Lesson

/**
 * Экспорт расписания недели в печатный A4 альбомный PDF (`842×595` pt).
 */
object SchedulePdfExporter {
    fun exportToFile(
        context: Context,
        lessonsByDate: Map<LocalDate, List<Lesson>>,
        studentName: String?,
        weekLabel: String,
    ): ExportedFile {
        val pageWidth = 842
        val pageHeight = 595
        val doc = PdfDocument()

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(40, 40, 40)
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(90, 82, 74)
            textSize = 10f
        }
        val dayHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(214, 93, 14)
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(40, 40, 40)
            textSize = 9.5f
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(110, 102, 92)
            textSize = 8f
        }
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(251, 246, 232)
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(213, 196, 161)
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }

        val headerTitle = if (!studentName.isNullOrBlank()) "Расписание — $studentName" else "Расписание"
        val cols = 3
        val gap = 12f
        val leftMargin = 28f
        val topStart = 66f
        val availableHeight = pageHeight - topStart - 28f
        val colWidth = (pageWidth - leftMargin * 2 - gap * (cols - 1)) / cols
        val cardPadding = 40f
        val minStep = 22f
        val maxLessonsPerCard = ((availableHeight - cardPadding) / minStep).toInt()
        val cards = lessonsByDate.entries.flatMap { (date, dayLessons) ->
            val chunks = dayLessons.sortedBy { it.number }.chunked(maxLessonsPerCard)
                .ifEmpty { listOf(emptyList()) }
            chunks.mapIndexed { index, lessons ->
                Triple(date, lessons, index > 0)
            }
        }
        val rows = cards.chunked(cols)
        val rowHeights = rows.map { row ->
            cardPadding + row.maxOf { (_, lessons, _) -> lessons.size.coerceAtLeast(1) } * minStep
        }

        var rowIndex = 0
        var pageNumber = 1
        do {
            val firstRow = rowIndex
            var usedHeight = 0f
            while (rowIndex < rows.size) {
                val nextHeight = rowHeights[rowIndex] + if (rowIndex == firstRow) 0f else gap
                if (usedHeight + nextHeight > availableHeight) break
                usedHeight += nextHeight
                rowIndex++
            }
            val extraRowHeight = (availableHeight - usedHeight) / (rowIndex - firstRow).coerceAtLeast(1)
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber++).create())
            val canvas = page.canvas
            canvas.drawText(headerTitle, 28f, 34f, titlePaint)
            canvas.drawText(weekLabel, 28f, 50f, subPaint)

            var top = topStart
            for (index in firstRow until rowIndex) {
                val rowHeight = rowHeights[index] + extraRowHeight
                rows[index].forEachIndexed { col, (date, dayLessons, isContinuation) ->
                    val left = leftMargin + col * (colWidth + gap)
                    val right = left + colWidth
                    val bottom = top + rowHeight

                    canvas.drawRoundRect(left, top, right, bottom, 8f, 8f, cardPaint)
                    canvas.drawRoundRect(left, top, right, bottom, 8f, 8f, borderPaint)
                    val dayHeader = DateFormatting.weekdayAndDate(date) + if (isContinuation) " · прод." else ""
                    canvas.drawText(dayHeader, left + 10f, top + 18f, dayHeaderPaint)

                    if (dayLessons.isEmpty()) {
                        canvas.drawText("Уроков нет", left + 10f, top + 38f, mutedPaint)
                    } else {
                        var y = top + 34f
                        val step = ((rowHeight - cardPadding) / dayLessons.size).coerceAtMost(26f)
                        dayLessons.forEach { lesson ->
                            val name = buildString {
                                append("${lesson.number}. ${lesson.subjectName}")
                                if (lesson.isCancelled) append(" (отм.)")
                            }
                            canvas.drawText(ExportManager.ellipsizeText(name, bodyPaint, colWidth - 20f), left + 10f, y, bodyPaint)
                            val meta = buildString {
                                append("${DateFormatting.formatTime(lesson.startTime)}–${DateFormatting.formatTime(lesson.endTime)}")
                                lesson.room?.takeIf { it.isNotBlank() }?.let { append(" · каб. $it") }
                            }
                            canvas.drawText(meta, left + 20f, y + 10f, mutedPaint)
                            y += step
                        }
                    }
                }
                top += rowHeight + gap
            }

            canvas.drawText("Гранит · ${DateFormatting.weekdayAndDate(AppClock.today.value)}", pageWidth - 150f, pageHeight - 12f, mutedPaint)
            doc.finishPage(page)
        } while (rowIndex < rows.size)

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "granit_schedule_${AppClock.today.value}_${java.util.UUID.randomUUID()}.pdf")
        try {
            FileOutputStream(file).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
        val uri = FileProvider.getUriForFile(context, ExportManager.authority(context), file)
        return ExportManager.exportedFromUri(file, uri, "application/pdf", "Расписание (PDF)")
    }
}
