package ru.granit.diary.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import ru.granit.diary.core.model.calculator.GradeCalculator
import ru.granit.diary.core.model.calculator.GradeDistribution
import ru.granit.diary.core.model.entity.Lesson
import ru.granit.diary.provider.spb.api.DownloadedFile
import ru.granit.diary.ui.theme.SubjectColors
import androidx.compose.ui.graphics.toArgb

data class ExportedFile(
    val file: File,
    val uri: Uri,
    val mimeType: String,
    val fileName: String,
    val title: String,
    val isImage: Boolean,
)

enum class ScheduleImageOrientation(val label: String) {
    VERTICAL("вертикально"),
    HORIZONTAL("горизонтально"),
}

data class PdfSubjectRow(
    val subjectName: String,
    val average: Double?,
    val projectedFinal: Int?,
    val gradesText: String,
)

/**
 * Экспорт расписания (.ics), сводки оценок (PDF), JSON-бэкапа и открытие скачанных вложений через FileProvider.
 */
object ExportManager {

    private const val ICS_TZ = "Europe/Moscow"
    private val ICS_DT_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val ICS_UTC_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")

    fun authority(context: Context): String = "${context.packageName}.fileprovider"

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
                appendLine("END:VEVENT")
            }
            appendLine("END:VCALENDAR")
        }
    }

    fun saveToDevice(context: Context, exported: ExportedFile): String? {
        return try {
            val resolver = context.contentResolver
            val folder = "Гранит"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val (collection, relativePath) = if (exported.isImage) {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                        "${Environment.DIRECTORY_PICTURES}/$folder"
                } else {
                    MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to
                        "${Environment.DIRECTORY_DOWNLOADS}/$folder"
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, exported.fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, exported.mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val targetUri = resolver.insert(collection, values) ?: return null
                try {
                    resolver.openOutputStream(targetUri)?.use { out ->
                        exported.file.inputStream().use { inp -> inp.copyTo(out) }
                    } ?: run {
                        resolver.delete(targetUri, null, null)
                        return null
                    }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(targetUri, values, null, null)
                } catch (_: Exception) {
                    resolver.delete(targetUri, null, null)
                    return null
                }
                "$relativePath/${exported.fileName}"
            } else {
                val baseDir = if (exported.isImage) {
                    context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                } else {
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                } ?: return null
                val destDir = File(baseDir, folder).apply { mkdirs() }
                val dest = File(destDir, exported.fileName)
                exported.file.copyTo(dest, overwrite = true)
                dest.absolutePath
            }
        } catch (_: Exception) {
            null
        }
    }

    fun exportedFromUri(file: File, uri: Uri, mimeType: String, title: String): ExportedFile =
        ExportedFile(
            file = file,
            uri = uri,
            mimeType = mimeType,
            fileName = file.name,
            title = title,
            isImage = mimeType.startsWith("image/", ignoreCase = true),
        )

    fun exportScheduleToIcs(context: Context, lessons: List<Lesson>, studentName: String?): Uri {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "granit_schedule_${LocalDate.now()}.ics")
        file.writeText(buildIcsContent(lessons, studentName), Charsets.UTF_8)
        return FileProvider.getUriForFile(context, authority(context), file)
    }

    fun exportBackupJson(context: Context, json: String): Uri {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "granit_backup_${LocalDate.now()}.json")
        file.writeText(json, Charsets.UTF_8)
        return FileProvider.getUriForFile(context, authority(context), file)
    }

    fun exportGradesPdf(
        context: Context,
        studentName: String?,
        periodTitle: String,
        overallAverage: Double?,
        roundingThreshold: Double,
        distribution: GradeDistribution,
        rows: List<PdfSubjectRow>,
    ): Uri {
        val pageWidth = 595 // A4 @ 72dpi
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

            // KPI box
            canvas.drawRoundRect(margin, y, pageWidth - margin, y + 48f, 10f, 10f, cardBgPaint)
            val avgStr = overallAverage?.let(DateFormatting::formatAverage) ?: "—"
            val avgPaint = Paint(titlePaint).apply { textSize = 18f }
            canvas.drawText("Средний балл: $avgStr", margin + 14f, y + 29f, avgPaint)
            val distStr = "5: ${distribution.count5}   4: ${distribution.count4}   3: ${distribution.count3}   2: ${distribution.count2}"
            canvas.drawText(distStr, pageWidth - margin - 205f, y + 28f, bodyPaint)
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
            val subj = if (row.subjectName.length > 26) row.subjectName.take(25) + "…" else row.subjectName
            canvas.drawText(subj, margin, y, bodyPaint)
            val gradesShort = if (row.gradesText.length > 42) row.gradesText.take(41) + "…" else row.gradesText
            canvas.drawText(gradesShort, margin + 185f, y, subtitlePaint)

            val avgText = row.average?.let(DateFormatting::formatAverage) ?: "—"
            val avgColor = when (row.average?.let { GradeCalculator.projectFinalGrade(it, roundingThreshold) }) {
                5 -> Color.rgb(22, 163, 74)
                4 -> Color.rgb(37, 99, 235)
                3 -> Color.rgb(180, 120, 0)
                2 -> Color.rgb(220, 38, 38)
                else -> Color.rgb(90, 96, 108)
            }
            val coloredPaint = Paint(bodyPaint).apply {
                color = avgColor
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(avgText, pageWidth - margin - 95f, y, coloredPaint)
            canvas.drawText(row.projectedFinal?.toString() ?: "—", pageWidth - margin - 24f, y, coloredPaint)
            y += 9f
            canvas.drawLine(margin, y, pageWidth - margin, y, dividerPaint)
            y += 17f
        }

        val footerPaint = Paint(subtitlePaint).apply { textSize = 9f }
        canvas.drawText("Сформировано в приложении «Гранит» · ${DateFormatting.weekdayAndDate(LocalDate.now())}", margin, pageHeight - 24f, footerPaint)
        doc.finishPage(page)

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "granit_grades_${LocalDate.now()}.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return FileProvider.getUriForFile(context, authority(context), file)
    }

    fun saveAttachmentToCache(context: Context, file: DownloadedFile): Pair<Uri, String> {
        val saved = saveAttachmentToFile(context, file)
        return saved.second to saved.third
    }

    fun saveAttachmentToFile(context: Context, file: DownloadedFile): Triple<File, Uri, String> {
        val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
        val out = File(dir, file.fileName)
        out.writeBytes(file.bytes)
        val uri = FileProvider.getUriForFile(context, authority(context), out)
        val ext = out.extension.lowercase()
        val mime = file.contentType
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "*/*"
        return Triple(out, uri, mime)
    }

    fun shareUri(context: Context, uri: Uri, mimeType: String, chooserTitle: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(intent, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(context, "Нет приложения для отправки файла", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    fun openUri(context: Context, uri: Uri, mimeType: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(Intent.createChooser(intent, "Открыть файл").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: android.content.ActivityNotFoundException) {
            false
        }
    }

    fun exportSummaryCardPng(
        context: Context,
        title: String,
        subtitle: String,
        averageText: String,
        qualityText: String,
        streakText: String,
        distribution: GradeDistribution,
    ): Uri {
        val width = 1080
        val height = 720
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Фон карточки
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                Color.rgb(20, 29, 48),
                Color.rgb(33, 52, 86),
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 48f, 48f, bgPaint)

        val whiteTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 48f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(200, 220, 230, 250)
            textSize = 28f
        }
        val bigNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 112f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(185, 200, 214, 240)
            textSize = 24f
        }
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(38, 255, 255, 255)
        }

        canvas.drawText(title, 64f, 96f, whiteTitle)
        canvas.drawText(subtitle, 64f, 140f, mutedPaint)

        // KPI средний балл
        canvas.drawRoundRect(64f, 190f, 520f, 410f, 32f, 32f, cardPaint)
        canvas.drawText("Средний балл", 96f, 242f, labelPaint)
        canvas.drawText(averageText, 96f, 368f, bigNumPaint)

        // Правые KPI
        canvas.drawRoundRect(556f, 190f, 1016f, 290f, 24f, 24f, cardPaint)
        canvas.drawText("Качество знаний", 588f, 228f, labelPaint)
        canvas.drawText(qualityText, 588f, 270f, Paint(whiteTitle).apply { textSize = 36f })

        canvas.drawRoundRect(556f, 310f, 1016f, 410f, 24f, 24f, cardPaint)
        canvas.drawText("Серия хороших оценок", 588f, 348f, labelPaint)
        canvas.drawText(streakText, 588f, 390f, Paint(whiteTitle).apply { textSize = 36f })

        // Распределение оценок
        canvas.drawRoundRect(64f, 446f, 1016f, 608f, 32f, 32f, cardPaint)
        canvas.drawText("Распределение оценок", 96f, 492f, labelPaint)
        val total = distribution.total.coerceAtLeast(1).toFloat()
        val barLeft = 96f
        val barRight = 984f
        val barTop = 516f
        val barHeight = 32f
        val segments = listOf(
            distribution.count5 to Color.rgb(34, 197, 94),
            distribution.count4 to Color.rgb(59, 130, 246),
            distribution.count3 to Color.rgb(234, 179, 8),
            distribution.count2 to Color.rgb(239, 68, 68),
        )
        var cursorX = barLeft
        val fullW = barRight - barLeft
        segments.forEach { (count, col) ->
            if (count > 0) {
                val segW = fullW * (count / total)
                canvas.drawRect(cursorX, barTop, cursorX + segW, barTop + barHeight, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col })
                cursorX += segW
            }
        }
        canvas.drawText(
            "5: ${distribution.count5}     4: ${distribution.count4}     3: ${distribution.count3}     2: ${distribution.count2}",
            96f,
            586f,
            mutedPaint,
        )

        canvas.drawText("Дневник «Гранит» · ${DateFormatting.weekdayAndDate(LocalDate.now())}", 64f, 672f, labelPaint)

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "granit_summary_${LocalDate.now()}.png")
        FileOutputStream(file).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 95, it) }
        bitmap.recycle()
        return FileProvider.getUriForFile(context, authority(context), file)
    }

    /**
     * Экспорт расписания недели в виде стильной PNG-картинки для обоев телефона (1080×2400)
     * или альбомной таблицы (1920×1080).
     */
    fun exportScheduleImagePng(
        context: Context,
        lessonsByDate: Map<LocalDate, List<Lesson>>,
        studentName: String?,
        weekLabel: String,
        orientation: ScheduleImageOrientation,
    ): Uri {
        val isVertical = orientation == ScheduleImageOrientation.VERTICAL
        val width = if (isVertical) 1080 else 1920
        val height = if (isVertical) 2400 else 1080
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Глубокий тёмно-синий градиент, отлично читаемый на обоях экрана блокировки
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                Color.rgb(12, 18, 34),
                Color.rgb(24, 37, 64),
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Декоративное мягкое свечение
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(
                width * 0.85f, height * 0.12f, width * 0.55f,
                Color.argb(46, 59, 130, 246),
                Color.TRANSPARENT,
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), glowPaint)

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(30, 255, 255, 255) }
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(36, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = if (isVertical) 48f else 42f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 203, 213, 225)
            textSize = if (isVertical) 26f else 24f
        }
        val dayTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(147, 197, 253)
            textSize = if (isVertical) 30f else 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(35, 255, 255, 255)
            strokeWidth = 1.5f
        }
        val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(180, 203, 213, 225)
            textSize = if (isVertical) 23f else 18f
        }
        val subjectPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = if (isVertical) 26f else 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cancelledPaint = Paint(subjectPaint).apply {
            color = Color.argb(135, 248, 113, 113)
            isStrikeThruText = true
        }
        val roomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(175, 203, 213, 225)
            textSize = if (isVertical) 22f else 17f
            textAlign = Paint.Align.RIGHT
        }
        val emptyDayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(145, 203, 213, 225)
            textSize = if (isVertical) 24f else 19f
        }

        val sortedDates = lessonsByDate.keys.sorted()
        val headerSub = buildString {
            if (!studentName.isNullOrBlank()) append("$studentName · ")
            append(weekLabel)
        }

        if (isVertical) {
            // Безопасный верхний отступ для часов экрана блокировки
            val topHeaderY = 300f
            val sidePad = 48f
            val bottomPad = 140f
            canvas.drawText("Расписание", sidePad, topHeaderY, titlePaint)
            canvas.drawText(headerSub, sidePad, topHeaderY + 40f, subPaint)

            val daysCount = sortedDates.size.coerceAtLeast(1)
            val areaTop = topHeaderY + 72f
            val areaHeight = height - bottomPad - areaTop
            val gap = 20f
            val cardHeight = (areaHeight - gap * (daysCount - 1)) / daysCount

            sortedDates.forEachIndexed { idx, date ->
                val dayLessons = lessonsByDate[date].orEmpty().sortedBy { it.number }
                val cardTop = areaTop + idx * (cardHeight + gap)
                val cardBottom = cardTop + cardHeight
                val right = width - sidePad
                canvas.drawRoundRect(sidePad, cardTop, right, cardBottom, 28f, 28f, cardPaint)
                canvas.drawRoundRect(sidePad, cardTop, right, cardBottom, 28f, 28f, cardBorderPaint)

                val dayHeader = "${DateFormatting.weekdayAndDate(date)}"
                canvas.drawText(dayHeader, sidePad + 28f, cardTop + 44f, dayTitlePaint)
                canvas.drawLine(sidePad + 28f, cardTop + 58f, right - 28f, cardTop + 58f, dividerPaint)

                if (dayLessons.isEmpty()) {
                    canvas.drawText("Уроков нет", sidePad + 28f, cardTop + 104f, emptyDayPaint)
                } else {
                    val contentTop = cardTop + 72f
                    val available = (cardBottom - contentTop - 16f).coerceAtLeast(36f)
                    val maxRows = dayLessons.size.coerceAtMost(8)
                    val rowStep = (available / maxRows.coerceAtLeast(1)).coerceIn(28f, 44f)
                    dayLessons.take(maxRows).forEachIndexed { rIdx, lesson ->
                        val baselineY = contentTop + rIdx * rowStep + rowStep * 0.62f
                        val timeText = DateFormatting.formatTime(lesson.startTime)
                        canvas.drawText(timeText, sidePad + 28f, baselineY, timePaint)

                        val dotColor = SubjectColors.colorFor(lesson.subjectName).toArgb()
                        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor }
                        canvas.drawCircle(sidePad + 114f, baselineY - 8f, 6f, dotPaint)

                        val paint = if (lesson.isCancelled) cancelledPaint else subjectPaint
                        val rawName = if (lesson.isCancelled) "${lesson.subjectName} (отм.)" else lesson.subjectName
                        val nameShort = ellipsizeText(rawName, paint, (right - sidePad) - 290f)
                        canvas.drawText(nameShort, sidePad + 132f, baselineY, paint)

                        lesson.room?.takeIf { it.isNotBlank() }?.let { room ->
                            canvas.drawText("каб. $room", right - 28f, baselineY, roomPaint)
                        }
                    }
                }
            }
            val footerPaint = Paint(subPaint).apply { textSize = 20f; textAlign = Paint.Align.CENTER }
            canvas.drawText("Гранит · ${DateFormatting.weekdayAndDate(LocalDate.now())}", width / 2f, height - 80f, footerPaint)
        } else {
            // Горизонтальный альбомный макет (1920×1080)
            val sidePad = 48f
            val topHeaderY = 82f
            canvas.drawText("Расписание", sidePad, topHeaderY, titlePaint)
            canvas.drawText(headerSub, sidePad, topHeaderY + 36f, subPaint)

            val daysCount = sortedDates.size.coerceAtLeast(1)
            val areaTop = 148f
            val areaBottom = height - 70f
            val gap = 18f
            val colWidth = (width - sidePad * 2f - gap * (daysCount - 1)) / daysCount

            sortedDates.forEachIndexed { idx, date ->
                val dayLessons = lessonsByDate[date].orEmpty().sortedBy { it.number }
                val left = sidePad + idx * (colWidth + gap)
                val right = left + colWidth
                canvas.drawRoundRect(left, areaTop, right, areaBottom, 24f, 24f, cardPaint)
                canvas.drawRoundRect(left, areaTop, right, areaBottom, 24f, 24f, cardBorderPaint)

                canvas.drawText(DateFormatting.weekdayAndDate(date), left + 20f, areaTop + 44f, dayTitlePaint)
                canvas.drawLine(left + 20f, areaTop + 60f, right - 20f, areaTop + 60f, dividerPaint)

                if (dayLessons.isEmpty()) {
                    canvas.drawText("Уроков нет", left + 20f, areaTop + 108f, emptyDayPaint)
                } else {
                    val contentTop = areaTop + 76f
                    val available = areaBottom - contentTop - 20f
                    val maxRows = dayLessons.size.coerceAtMost(8)
                    val rowStep = (available / maxRows.coerceAtLeast(1)).coerceIn(66f, 96f)
                    dayLessons.take(maxRows).forEachIndexed { rIdx, lesson ->
                        val topY = contentTop + rIdx * rowStep
                        val dotColor = SubjectColors.colorFor(lesson.subjectName).toArgb()
                        canvas.drawCircle(left + 26f, topY + 26f, 5.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor })

                        val paint = if (lesson.isCancelled) cancelledPaint else subjectPaint
                        val rawName = if (lesson.isCancelled) "${lesson.subjectName} (отм.)" else lesson.subjectName
                        val nameShort = ellipsizeText(rawName, paint, colWidth - 62f)
                        canvas.drawText(nameShort, left + 40f, topY + 32f, paint)

                        val meta = buildString {
                            append("${lesson.number} · ${DateFormatting.formatTime(lesson.startTime)}–${DateFormatting.formatTime(lesson.endTime)}")
                            lesson.room?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                        }
                        canvas.drawText(ellipsizeText(meta, timePaint, colWidth - 62f), left + 40f, topY + 56f, timePaint)
                        if (rIdx < maxRows - 1) {
                            canvas.drawLine(left + 20f, topY + rowStep - 8f, right - 20f, topY + rowStep - 8f, dividerPaint)
                        }
                    }
                }
            }

            val footerPaint = Paint(subPaint).apply { textSize = 18f; textAlign = Paint.Align.RIGHT }
            canvas.drawText("Гранит · ${DateFormatting.weekdayAndDate(LocalDate.now())}", width - sidePad, height - 28f, footerPaint)
        }

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val suffix = if (isVertical) "vertical" else "horizontal"
        val file = File(dir, "granit_schedule_${suffix}_${LocalDate.now()}.png")
        FileOutputStream(file).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 95, it) }
        bitmap.recycle()
        return FileProvider.getUriForFile(context, authority(context), file)
    }

    private fun ellipsizeText(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end.coerceAtLeast(1)) + "…"
    }

    /**
     * Удаляет устаревшие временные файлы экспортов и вложений старше [maxAgeDays] дней.
     */
    fun pruneOldCache(context: Context, maxAgeDays: Int = 7): Int {
        val cutoffMillis = System.currentTimeMillis() - maxAgeDays * 24L * 60L * 60L * 1000L
        var removed = 0
        listOf("exports", "attachments").forEach { sub ->
            val dir = File(context.cacheDir, sub)
            if (!dir.isDirectory) return@forEach
            dir.listFiles()?.forEach { f ->
                if (f.isFile && f.lastModified() < cutoffMillis && f.delete()) {
                    removed++
                }
            }
        }
        return removed
    }

    private fun escapeIcs(raw: String): String = raw
        .replace("\\", "\\\\")
        .replace(";", "\\;")
        .replace(",", "\\,")
        .replace("\n", "\\n")
}
