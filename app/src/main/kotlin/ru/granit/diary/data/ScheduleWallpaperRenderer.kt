package ru.granit.diary.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import ru.granit.diary.core.model.entity.Lesson

/**
 * Рендерер вертикальных (1080×2400) и горизонтальных (1920×1080) обоев расписания.
 */
object ScheduleWallpaperRenderer {

    fun exportToFile(
        context: Context,
        lessonsByDate: Map<LocalDate, List<Lesson>>,
        studentName: String?,
        weekLabel: String,
        options: WallpaperOptions,
    ): ExportedFile {
        val isVertical = options.orientation == ScheduleImageOrientation.VERTICAL
        val bitmap = renderBitmap(lessonsByDate, studentName, weekLabel, options)
        val today = AppClock.today.value
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val suffix = if (isVertical) "vertical" else "horizontal"
        val file = File(dir, "granit_schedule_${suffix}_${options.theme.name.lowercase()}_${today}_${java.util.UUID.randomUUID()}.png")
        try {
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 95, it) }
        } finally {
            bitmap.recycle()
        }
        val uri = FileProvider.getUriForFile(context, ExportManager.authority(context), file)
        return ExportManager.exportedFromUri(file, uri, "image/png", "Обои расписания (${options.orientation.label})")
    }

    fun renderBitmap(
        lessonsByDate: Map<LocalDate, List<Lesson>>,
        studentName: String?,
        weekLabel: String,
        options: WallpaperOptions,
    ): Bitmap {
        val isVertical = options.orientation == ScheduleImageOrientation.VERTICAL
        val width = if (isVertical) 1080 else 1920
        val height = if (isVertical) 2400 else 1080
        val sortedDates = lessonsByDate.keys.sorted()
        val daysCount = sortedDates.size.coerceAtLeast(1)
        val areaTop = if (isVertical) 372f else 148f
        val areaBottom = height - if (isVertical) 140f else 70f
        val areaHeight = areaBottom - areaTop
        val totalRows = lessonsByDate.values.sumOf { it.size.coerceAtLeast(1) }.coerceAtLeast(1)
        val maxRows = (lessonsByDate.values.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)
        val scale = if (isVertical) {
            (areaHeight / (16f * (daysCount - 1) + 72f * daysCount + 32f * totalRows)).coerceAtMost(1f)
        } else {
            ((areaHeight - 94f) / (80f * maxRows)).coerceAtMost(1f)
        }
        require(scale >= if (isVertical) 17f / 26f else 15f / 19f) {
            "Расписание не помещается на обои с читаемым размером текста. Используйте PDF."
        }

        val bitmap = createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val isLight = options.theme == WallpaperTheme.LIGHT ||
            options.theme == WallpaperTheme.GRUVBOX_LIGHT ||
            options.theme == WallpaperTheme.WARM_PAPER
        val (bgStart, bgEnd, glowColor) = when (options.theme) {
            WallpaperTheme.DARK -> Triple(Color.rgb(12, 18, 34), Color.rgb(24, 37, 64), Color.argb(46, 59, 130, 246))
            WallpaperTheme.LIGHT -> Triple(Color.rgb(241, 245, 249), Color.rgb(226, 232, 240), Color.argb(38, 59, 130, 246))
            WallpaperTheme.AMOLED -> Triple(Color.BLACK, Color.rgb(8, 8, 12), Color.argb(28, 99, 102, 241))
            WallpaperTheme.AMOLED_GOLD -> Triple(Color.BLACK, Color.rgb(12, 10, 6), Color.argb(36, 212, 161, 74))
            WallpaperTheme.GRUVBOX_DARK -> Triple(Color.rgb(29, 32, 33), Color.rgb(40, 40, 40), Color.argb(46, 254, 128, 25))
            WallpaperTheme.GRUVBOX_LIGHT -> Triple(Color.rgb(251, 241, 199), Color.rgb(242, 229, 188), Color.argb(42, 214, 93, 14))
            WallpaperTheme.MONOSPACE_SLATE -> Triple(Color.rgb(18, 22, 28), Color.rgb(27, 34, 44), Color.argb(32, 148, 163, 184))
            WallpaperTheme.WARM_PAPER -> Triple(Color.rgb(250, 247, 240), Color.rgb(242, 237, 226), Color.argb(34, 180, 140, 90))
            WallpaperTheme.MATERIAL_YOU -> {
                val r = Color.red(options.accentColorArgb)
                val g = Color.green(options.accentColorArgb)
                val b = Color.blue(options.accentColorArgb)
                Triple(
                    Color.rgb((r * 0.14f).toInt(), (g * 0.14f).toInt(), (b * 0.14f).toInt()),
                    Color.rgb((r * 0.28f).toInt(), (g * 0.28f).toInt(), (b * 0.28f).toInt()),
                    Color.argb(72, r, g, b),
                )
            }
        }
        canvas.drawRect(
            0f, 0f, width.toFloat(), height.toFloat(),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), bgStart, bgEnd, Shader.TileMode.CLAMP)
            },
        )
        canvas.drawRect(
            0f, 0f, width.toFloat(), height.toFloat(),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(width * 0.85f, height * 0.12f, width * 0.55f, glowColor, Color.TRANSPARENT, Shader.TileMode.CLAMP)
            },
        )

        val textPrimary = when (options.theme) {
            WallpaperTheme.GRUVBOX_DARK -> Color.rgb(235, 219, 178)
            WallpaperTheme.GRUVBOX_LIGHT -> Color.rgb(40, 40, 40)
            WallpaperTheme.WARM_PAPER -> Color.rgb(34, 30, 26)
            WallpaperTheme.LIGHT -> Color.rgb(15, 23, 42)
            else -> Color.WHITE
        }
        val textSecondary = when (options.theme) {
            WallpaperTheme.GRUVBOX_DARK -> Color.argb(200, 189, 174, 147)
            WallpaperTheme.GRUVBOX_LIGHT -> Color.argb(200, 80, 73, 69)
            WallpaperTheme.WARM_PAPER -> Color.argb(200, 96, 86, 74)
            WallpaperTheme.LIGHT -> Color.argb(190, 51, 65, 85)
            else -> Color.argb(190, 203, 213, 225)
        }
        val dayAccent = when (options.theme) {
            WallpaperTheme.LIGHT -> Color.rgb(37, 99, 235)
            WallpaperTheme.AMOLED_GOLD -> Color.rgb(212, 161, 74)
            WallpaperTheme.MONOSPACE_SLATE -> Color.rgb(148, 163, 184)
            WallpaperTheme.WARM_PAPER -> Color.rgb(154, 92, 34)
            WallpaperTheme.GRUVBOX_DARK -> Color.rgb(254, 128, 25)
            WallpaperTheme.GRUVBOX_LIGHT -> Color.rgb(214, 93, 14)
            WallpaperTheme.MATERIAL_YOU -> Color.rgb(
                (Color.red(options.accentColorArgb) + 90).coerceAtMost(255),
                (Color.green(options.accentColorArgb) + 90).coerceAtMost(255),
                (Color.blue(options.accentColorArgb) + 90).coerceAtMost(255),
            )
            else -> Color.rgb(147, 197, 253)
        }
        val cardFill = when (options.theme) {
            WallpaperTheme.GRUVBOX_DARK -> Color.argb(215, 50, 48, 47)
            WallpaperTheme.GRUVBOX_LIGHT -> Color.argb(225, 253, 245, 216)
            WallpaperTheme.WARM_PAPER -> Color.argb(235, 255, 253, 248)
            WallpaperTheme.LIGHT -> Color.argb(220, 255, 255, 255)
            else -> Color.argb(30, 255, 255, 255)
        }
        val cardTodayFill = when (options.theme) {
            WallpaperTheme.GRUVBOX_DARK -> Color.argb(64, 254, 128, 25)
            WallpaperTheme.GRUVBOX_LIGHT -> Color.argb(245, 249, 233, 211)
            WallpaperTheme.WARM_PAPER -> Color.argb(245, 244, 234, 216)
            WallpaperTheme.LIGHT -> Color.argb(245, 239, 246, 255)
            else -> Color.argb(54, Color.red(dayAccent), Color.green(dayAccent), Color.blue(dayAccent))
        }
        val today = AppClock.today.value
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardFill }
        val cardTodayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardTodayFill }
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) Color.argb(40, 15, 23, 42) else Color.argb(36, 255, 255, 255)
            style = Paint.Style.STROKE; strokeWidth = 2f
        }
        val cardTodayBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(165, Color.red(dayAccent), Color.green(dayAccent), Color.blue(dayAccent))
            style = Paint.Style.STROKE; strokeWidth = 3f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary; textSize = if (isVertical) 48f else 42f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textSecondary; textSize = if (isVertical) 26f else 24f }
        val dayTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = dayAccent; textSize = if (isVertical) 30f * scale else 24f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) Color.argb(28, 15, 23, 42) else Color.argb(35, 255, 255, 255); strokeWidth = 1.5f
        }
        val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textSecondary; textSize = (if (isVertical) 23f else 17f) * scale }
        val subjectPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary; textSize = (if (isVertical) 26f else 19f) * scale; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cancelledPaint = Paint(subjectPaint).apply {
            color = if (isLight) Color.argb(175, 220, 38, 38) else Color.argb(135, 248, 113, 113); isStrikeThruText = true
        }
        val roomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary; textSize = (if (isVertical) 22f else 17f) * scale; textAlign = Paint.Align.RIGHT
        }
        val emptyDayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textSecondary; textSize = if (isVertical) 24f * scale else 19f }

        val headerSub = buildString {
            if (!studentName.isNullOrBlank()) append("$studentName · ")
            append(weekLabel)
        }

        if (isVertical) {
            val topHeaderY = 300f
            val sidePad = 48f
            canvas.drawText("Расписание", sidePad, topHeaderY, titlePaint)
            canvas.drawText(headerSub, sidePad, topHeaderY + 40f, subPaint)
            val gap = 16f * scale
            val cardPadding = 72f * scale
            val available = areaHeight - gap * (daysCount - 1) - cardPadding * daysCount
            val rowStep = (available / totalRows).coerceAtMost(44f * scale)
            val extraCardHeight = (available - rowStep * totalRows) / daysCount
            val subjectMetrics = subjectPaint.fontMetrics
            val baselineOffset = (rowStep - subjectMetrics.ascent - subjectMetrics.descent) / 2f
            var cardTop = areaTop

            sortedDates.forEach { date ->
                val isToday = options.highlightToday && date == today
                val dayLessons = lessonsByDate[date].orEmpty().sortedBy { it.number }
                val cardBottom = cardTop + cardPadding + dayLessons.size.coerceAtLeast(1) * rowStep + extraCardHeight
                val right = width - sidePad
                canvas.drawRoundRect(sidePad, cardTop, right, cardBottom, 28f, 28f, if (isToday) cardTodayPaint else cardPaint)
                canvas.drawRoundRect(sidePad, cardTop, right, cardBottom, 28f, 28f, if (isToday) cardTodayBorderPaint else cardBorderPaint)
                canvas.drawText(DateFormatting.weekdayAndDate(date) + if (isToday) " · сегодня" else "", sidePad + 28f, cardTop + 36f * scale, dayTitlePaint)
                canvas.drawLine(sidePad + 28f, cardTop + 48f * scale, right - 28f, cardTop + 48f * scale, dividerPaint)

                val contentTop = cardTop + 60f * scale
                if (dayLessons.isEmpty()) {
                    canvas.drawText("Уроков нет", sidePad + 28f, contentTop + baselineOffset, emptyDayPaint)
                } else {
                    dayLessons.forEachIndexed { rIdx, lesson ->
                        val baselineY = contentTop + rIdx * rowStep + baselineOffset
                        var textStartX = sidePad + 28f
                        if (options.showTimes) {
                            canvas.drawText(DateFormatting.formatTime(lesson.startTime), textStartX, baselineY, timePaint)
                            textStartX += 84f * scale
                        } else {
                            canvas.drawText("${lesson.number}.", textStartX, baselineY, timePaint)
                            textStartX += 38f * scale
                        }
                        val roomReserve = if (options.showRooms && !lesson.room.isNullOrBlank()) 130f * scale else 32f
                        val paint = if (lesson.isCancelled) cancelledPaint else subjectPaint
                        val rawName = buildString {
                            append(lesson.subjectName)
                            if (lesson.isCancelled) append(" (отм.)")
                            if (options.showTeachers) lesson.teacherName?.takeIf { it.isNotBlank() }?.let { append(" · ${it.substringBefore(" ")}") }
                        }
                        canvas.drawText(ExportManager.ellipsizeText(rawName, paint, (right - textStartX) - roomReserve), textStartX, baselineY, paint)
                        if (options.showRooms) lesson.room?.takeIf { it.isNotBlank() }?.let { canvas.drawText("каб. $it", right - 28f, baselineY, roomPaint) }
                    }
                }
                cardTop = cardBottom + gap
            }
            val footerPaint = Paint(subPaint).apply { textSize = 20f; textAlign = Paint.Align.CENTER }
            canvas.drawText("Гранит · ${DateFormatting.weekdayAndDate(today)}", width / 2f, height - 80f, footerPaint)
        } else {
            val sidePad = 48f
            canvas.drawText("Расписание", sidePad, 82f, titlePaint)
            canvas.drawText(headerSub, sidePad, 118f, subPaint)
            val gap = 18f
            val colWidth = (width - sidePad * 2f - gap * (daysCount - 1)) / daysCount
            sortedDates.forEachIndexed { idx, date ->
                val isToday = options.highlightToday && date == today
                val dayLessons = lessonsByDate[date].orEmpty().sortedBy { it.number }
                val left = sidePad + idx * (colWidth + gap)
                val right = left + colWidth
                canvas.drawRoundRect(left, areaTop, right, areaBottom, 24f, 24f, if (isToday) cardTodayPaint else cardPaint)
                canvas.drawRoundRect(left, areaTop, right, areaBottom, 24f, 24f, if (isToday) cardTodayBorderPaint else cardBorderPaint)
                val dayHeader = DateFormatting.weekdayAndDate(date) + if (isToday) " ★" else ""
                canvas.drawText(ExportManager.ellipsizeText(dayHeader, dayTitlePaint, colWidth - 40f), left + 20f, areaTop + 44f, dayTitlePaint)
                canvas.drawLine(left + 20f, areaTop + 60f, right - 20f, areaTop + 60f, dividerPaint)
                if (dayLessons.isEmpty()) {
                    canvas.drawText("Уроков нет", left + 20f, areaTop + 108f, emptyDayPaint)
                } else {
                    val contentTop = areaTop + 74f
                    val available = areaBottom - contentTop - 20f
                    val rowStep = (available / dayLessons.size).coerceAtMost(108f)
                    val maxTextW = colWidth - 40f
                    dayLessons.forEachIndexed { rIdx, lesson ->
                        val topY = contentTop + rIdx * rowStep
                        val paint = if (lesson.isCancelled) cancelledPaint else subjectPaint
                        val rawName = if (lesson.isCancelled) "${lesson.subjectName} (отм.)" else lesson.subjectName
                        val lines = wrapTwoLines(rawName, paint, maxTextW)
                        lines.forEachIndexed { lIdx, line -> canvas.drawText(line, left + 20f, topY + (22f + lIdx * 22f) * scale, paint) }
                        val metaY = topY + (22f + lines.size * 22f) * scale
                        val meta = buildString {
                            append("${lesson.number}")
                            if (options.showTimes) append(" · ${DateFormatting.formatTime(lesson.startTime)}–${DateFormatting.formatTime(lesson.endTime)}")
                            if (options.showRooms) lesson.room?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                            if (options.showTeachers) lesson.teacherName?.takeIf { it.isNotBlank() }?.let { append(" · ${it.substringBefore(" ")}") }
                        }
                        canvas.drawText(ExportManager.ellipsizeText(meta, timePaint, maxTextW), left + 20f, metaY, timePaint)
                        if (rIdx < dayLessons.lastIndex) canvas.drawLine(left + 20f, topY + rowStep - 5f * scale, right - 20f, topY + rowStep - 5f * scale, dividerPaint)
                    }
                }
            }
            val footerPaint = Paint(subPaint).apply { textSize = 18f; textAlign = Paint.Align.RIGHT }
            canvas.drawText("Гранит · ${DateFormatting.weekdayAndDate(today)}", width - sidePad, height - 28f, footerPaint)
        }
        return bitmap
    }

    private fun wrapTwoLines(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (paint.measureText(text) <= maxWidth) return listOf(text)
        val words = text.split(" ").filter { it.isNotBlank() }
        if (words.size <= 1) return listOf(ExportManager.ellipsizeText(text, paint, maxWidth))
        val line1 = StringBuilder()
        var idx = 0
        while (idx < words.size) {
            val candidate = if (line1.isEmpty()) words[idx] else "$line1 ${words[idx]}"
            if (paint.measureText(candidate) <= maxWidth) {
                line1.clear().append(candidate)
                idx++
            } else {
                break
            }
        }
        if (line1.isEmpty()) return listOf(ExportManager.ellipsizeText(text, paint, maxWidth))
        val rest = words.drop(idx).joinToString(" ")
        return if (rest.isBlank()) listOf(line1.toString()) else listOf(line1.toString(), ExportManager.ellipsizeText(rest, paint, maxWidth))
    }
}
