package ru.granit.diary.data

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColorInt
import java.io.File
import java.io.FileOutputStream
import ru.granit.diary.core.model.entity.FinalGrade

/**
 * Экспорт архивных итоговых оценок за учебный год (или бланк «Мои итоги») в PNG-карточку.
 */
object ArchiveFinalsExporter {

    fun exportPngCard(
        context: Context,
        title: String,
        rows: List<Pair<String, List<FinalGrade>>>,
        darkTheme: Boolean = false,
    ): ExportedFile {
        val width = 1080
        val rowHeight = 68
        val headerHeight = 200
        val footerHeight = 96
        val height = (headerHeight + rows.size.coerceAtLeast(1) * rowHeight + footerHeight).coerceAtLeast(640)

        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)

        val bg = if (darkTheme) "#1C1B1F".toColorInt() else "#FAFAF7".toColorInt()
        val cardBg = if (darkTheme) "#2A282E".toColorInt() else "#FFFFFF".toColorInt()
        val textMain = if (darkTheme) "#F2F0EB".toColorInt() else "#1F2328".toColorInt()
        val textMuted = if (darkTheme) "#B5B1BA".toColorInt() else "#5F6672".toColorInt()
        val accent = if (darkTheme) "#FABD2F".toColorInt() else "#1D4ED8".toColorInt()

        canvas.drawColor(bg)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textMain
            textSize = 52f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textMain
            textSize = 30f
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textMuted
            textSize = 24f
        }
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg }

        canvas.drawText("ГРАНИТ", 64f, 82f, subtitlePaint)
        canvas.drawText(title, 64f, 146f, titlePaint)

        var y = headerHeight.toFloat()
        rows.forEachIndexed { idx, (subjectName, finals) ->
            if (idx % 2 == 0) {
                canvas.drawRoundRect(48f, y - 42f, width - 48f, y + 20f, 14f, 14f, cardPaint)
            }
            val safeName = if (subjectName.length > 34) subjectName.take(33) + "…" else subjectName
            canvas.drawText(safeName, 72f, y, bodyPaint)

            var bx = width - 86f
            finals.asReversed().take(3).forEach { fg ->
                val fill = when (fg.value) {
                    5 -> "#007D32".toColorInt()
                    4 -> "#0052C2".toColorInt()
                    3 -> "#8A5A00".toColorInt()
                    2 -> "#C92A2A".toColorInt()
                    1 -> "#6E1418".toColorInt()
                    else -> "#4B5563".toColorInt()
                }
                val bPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill }
                val bw = if (fg.rawValue.length > 2) 86f else 54f
                canvas.drawRoundRect(bx - bw, y - 34f, bx, y + 12f, 12f, 12f, bPaint)
                canvas.drawText(fg.rawValue, bx - bw / 2f, y - 2f, badgeTextPaint)
                bx -= bw + 12f
            }
            y += rowHeight
        }

        canvas.drawText(
            "Сформировано ${DateFormatting.weekdayAndDate(AppClock.today.value)} · Дневник «Гранит»",
            64f,
            height - 40f,
            mutedPaint,
        )

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeTitle = title.replace(Regex("[^a-zA-Z0-9а-яА-Я_-]+"), "_").trim('_')
        val file = File(dir, "granit_archive_${safeTitle}_${java.util.UUID.randomUUID()}.png")
        try {
            FileOutputStream(file).use { out ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            }
        } finally {
            bitmap.recycle()
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return ExportManager.exportedFromUri(file, uri, "image/png", title)
    }
}
