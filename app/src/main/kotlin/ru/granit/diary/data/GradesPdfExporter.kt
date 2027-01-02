package ru.granit.diary.data

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import ru.granit.diary.core.model.calculator.GradeCalculator
import ru.granit.diary.core.model.calculator.GradeDistribution

/**
 * Экспорт сводки оценок за период в печатный A4 PDF (`595×842` pt).
 */
object GradesPdfExporter {
    fun exportToFile(
        context: Context,
        studentName: String?,
        periodTitle: String,
        overallAverage: Double?,
        roundingThreshold: Double,
        distribution: GradeDistribution,
        rows: List<PdfSubjectRow>,
    ): ExportedFile {
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val doc = PdfDocument()

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 24, 28)
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(90, 96, 108)
            textSize = 11f
        }
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(55, 62, 74)
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(28, 30, 36)
            textSize = 10.5f
        }
        val dividerPaint = Paint().apply {
            color = Color.rgb(220, 224, 232)
            strokeWidth = 1f
        }
        val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(244, 246, 250)
        }
        val coloredPaint = Paint(bodyPaint).apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas: Canvas = page.canvas
        var y = 48f

        fun drawHeader() {
            canvas.drawText("Гранит — сводка оценок", margin, y, titlePaint)
            y += 18f
            val sub = buildString {
                if (!studentName.isNullOrBlank()) append("$studentName · ")
                append(periodTitle)
                append(" · порог ${DateFormatting.formatAverage(roundingThreshold)}")
            }
            canvas.drawText(sub, margin, y, subtitlePaint)
            y += 20f

            canvas.drawRoundRect(margin, y, pageWidth - margin, y + 48f, 10f, 10f, cardBgPaint)
            val avgStr = overallAverage?.let(DateFormatting::formatAverage) ?: "—"
            val avgPaint = Paint(titlePaint).apply { textSize = 18f }
            canvas.drawText("Средний балл: $avgStr", margin + 14f, y + 29f, avgPaint)
            val distStr = buildString {
                append("5: ${distribution.count5}   4: ${distribution.count4}   3: ${distribution.count3}   2: ${distribution.count2}")
                if (distribution.count1 > 0) append("   1: ${distribution.count1}")
            }
            canvas.drawText(distStr, pageWidth - margin - (if (distribution.count1 > 0) 240f else 205f), y + 28f, bodyPaint)
            y += 68f

            canvas.drawText("Предмет", margin, y, headerPaint)
            canvas.drawText("Оценки", margin + 185f, y, headerPaint)
            canvas.drawText("Средний", pageWidth - margin - 95f, y, headerPaint)
            canvas.drawText("Итог", pageWidth - margin - 32f, y, headerPaint)
            y += 8f
            canvas.drawLine(margin, y, pageWidth - margin, y, dividerPaint)
            y += 16f
        }

        drawHeader()

        for (row in rows) {
            if (y > pageHeight - 54f) {
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = 48f
            }
            val subjMaxW = 175f
            val subj = ExportManager.ellipsizeText(row.subjectName, bodyPaint, subjMaxW)
            canvas.drawText(subj, margin, y, bodyPaint)
            val gradesMaxW = (pageWidth - margin - 103f) - (margin + 185f)
            val gradesShort = ExportManager.ellipsizeText(row.gradesText, subtitlePaint, gradesMaxW)
            canvas.drawText(gradesShort, margin + 185f, y, subtitlePaint)

            val avgText = row.average?.let(DateFormatting::formatAverage) ?: "—"
            coloredPaint.color = when (row.average?.let { GradeCalculator.projectFinalGrade(it, roundingThreshold) }) {
                5 -> Color.rgb(22, 163, 74)
                4 -> Color.rgb(37, 99, 235)
                3 -> Color.rgb(180, 120, 0)
                2 -> Color.rgb(220, 38, 38)
                else -> Color.rgb(90, 96, 108)
            }
            canvas.drawText(avgText, pageWidth - margin - 95f, y, coloredPaint)
            canvas.drawText(row.projectedFinal?.toString() ?: "—", pageWidth - margin - 24f, y, coloredPaint)
            y += 9f
            canvas.drawLine(margin, y, pageWidth - margin, y, dividerPaint)
            y += 17f
        }

        val footerPaint = Paint(subtitlePaint).apply { textSize = 9f }
        canvas.drawText("Сформировано в приложении «Гранит» · ${DateFormatting.weekdayAndDate(AppClock.today.value)}", margin, pageHeight - 24f, footerPaint)
        doc.finishPage(page)

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "granit_grades_${AppClock.today.value}_${java.util.UUID.randomUUID()}.pdf")
        try {
            FileOutputStream(file).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
        val uri = FileProvider.getUriForFile(context, ExportManager.authority(context), file)
        return ExportManager.exportedFromUri(file, uri, "application/pdf", "Сводка оценок (PDF)")
    }
}
