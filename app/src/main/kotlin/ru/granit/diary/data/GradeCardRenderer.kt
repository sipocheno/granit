package ru.granit.diary.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate

/**
 * Рендерер карточки оценок за период (PNG) для отправки в мессенджеры.
 */
object GradeCardRenderer {
    fun renderToFile(
        context: Context,
        studentName: String?,
        periodTitle: String,
        overallAverage: Double?,
        rows: List<PdfSubjectRow>,
        darkTheme: Boolean = true,
    ): ExportedFile {
        val width = 1080
        val rowHeight = 56
        val height = (340 + rows.size.coerceAtLeast(1) * rowHeight + 120).coerceAtLeast(720)
        val bitmap = createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgStart = if (darkTheme) Color.rgb(15, 23, 42) else Color.rgb(248, 250, 252)
        val bgEnd = if (darkTheme) Color.rgb(30, 41, 59) else Color.rgb(226, 232, 240)
        canvas.drawRect(
            0f, 0f, width.toFloat(), height.toFloat(),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), bgStart, bgEnd, Shader.TileMode.CLAMP)
            },
        )
        val primaryText = if (darkTheme) Color.WHITE else Color.rgb(15, 23, 42)
        val mutedText = if (darkTheme) Color.argb(185, 203, 213, 225) else Color.argb(190, 71, 85, 105)
        val cardColor = if (darkTheme) Color.argb(36, 255, 255, 255) else Color.WHITE

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryText; textSize = 46f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mutedText; textSize = 26f }
        val avgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (darkTheme) Color.rgb(110, 231, 158) else Color.rgb(22, 163, 74)
            textSize = 56f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.RIGHT
        }
        val rowNamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primaryText; textSize = 25f }
        val rowAvgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryText; textSize = 25f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.RIGHT
        }
        val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (darkTheme) Color.argb(30, 255, 255, 255) else Color.argb(25, 15, 23, 42); strokeWidth = 1.5f
        }

        canvas.drawText("Табель оценок", 64f, 104f, titlePaint)
        val sub = listOfNotNull(studentName?.takeIf { it.isNotBlank() }, periodTitle).joinToString(" · ")
        canvas.drawText(sub, 64f, 148f, subPaint)
        canvas.drawText(overallAverage?.let(DateFormatting::formatAverage) ?: "—", width - 64f, 128f, avgPaint)

        val cardTop = 196f
        val cardBottom = height - 96f
        canvas.drawRoundRect(48f, cardTop, width - 48f, cardBottom, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardColor })

        var y = cardTop + 62f
        rows.forEachIndexed { idx, row ->
            canvas.drawText(ExportManager.ellipsizeText(row.subjectName, rowNamePaint, 700f), 84f, y, rowNamePaint)
            val valText = buildString {
                append(row.average?.let(DateFormatting::formatAverage) ?: "—")
                row.projectedFinal?.let { append("  →  $it") }
            }
            canvas.drawText(valText, width - 84f, y, rowAvgPaint)
            if (idx < rows.lastIndex) {
                canvas.drawLine(84f, y + 18f, width - 84f, y + 18f, divPaint)
            }
            y += rowHeight
        }
        val footerPaint = Paint(subPaint).apply { textSize = 20f; textAlign = Paint.Align.CENTER }
        canvas.drawText("Гранит · ${DateFormatting.weekdayAndDate(AppClock.today.value)}", width / 2f, height - 40f, footerPaint)

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val themeTag = if (darkTheme) "dark" else "light"
        val file = File(dir, "granit_grades_${themeTag}_${AppClock.today.value}_${java.util.UUID.randomUUID()}.png")
        try {
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 95, it) }
        } finally {
            bitmap.recycle()
        }
        val uri = FileProvider.getUriForFile(context, ExportManager.authority(context), file)
        return ExportManager.exportedFromUri(file, uri, "image/png", "Карточка оценок")
    }
}
