package ru.granit.diary.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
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
import ru.granit.diary.core.model.contract.DownloadedFile
import androidx.compose.ui.graphics.toArgb

enum class WallpaperTheme(val label: String) {
    DARK("Тёмная"),
    LIGHT("Светлая"),
    AMOLED("AMOLED"),
    MATERIAL_YOU("Material You"),
}

data class WallpaperOptions(
    val orientation: ScheduleImageOrientation = ScheduleImageOrientation.VERTICAL,
    val theme: WallpaperTheme = WallpaperTheme.DARK,
    val accentColorArgb: Int = Color.rgb(59, 130, 246),
    val useNextWeek: Boolean = false,
    val showRooms: Boolean = true,
    val showTeachers: Boolean = false,
    val showTimes: Boolean = true,
    val highlightToday: Boolean = true,
)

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
        val bitmap = createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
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
    ): Uri = exportScheduleImagePng(
        context = context,
        lessonsByDate = lessonsByDate,
        studentName = studentName,
        weekLabel = weekLabel,
        options = WallpaperOptions(orientation = orientation),
    )

    fun exportScheduleImagePng(
        context: Context,
        lessonsByDate: Map<LocalDate, List<Lesson>>,
        studentName: String?,
        weekLabel: String,
        options: WallpaperOptions,
    ): Uri {
        val isVertical = options.orientation == ScheduleImageOrientation.VERTICAL
        val bitmap = renderScheduleWallpaperBitmap(
            lessonsByDate = lessonsByDate,
            studentName = studentName,
            weekLabel = weekLabel,
            options = options,
        )
        val today = LocalDate.now()
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val suffix = if (isVertical) "vertical" else "horizontal"
        val file = File(dir, "granit_schedule_${suffix}_${options.theme.name.lowercase()}_$today.png")
        FileOutputStream(file).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 95, it) }
        bitmap.recycle()
        return FileProvider.getUriForFile(context, authority(context), file)
    }

    /**
     * Рендерит обои расписания в Bitmap для живого предпросмотра с pan/zoom в конструкторе.
     */
    fun renderScheduleWallpaperBitmap(
        lessonsByDate: Map<LocalDate, List<Lesson>>,
        studentName: String?,
        weekLabel: String,
        options: WallpaperOptions,
    ): android.graphics.Bitmap {
        val isVertical = options.orientation == ScheduleImageOrientation.VERTICAL
        val width = if (isVertical) 1080 else 1920
        val height = if (isVertical) 2400 else 1080
        val bitmap = createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val isLight = options.theme == WallpaperTheme.LIGHT
        val (bgStart, bgEnd, glowColor) = when (options.theme) {
            WallpaperTheme.DARK -> Triple(Color.rgb(12, 18, 34), Color.rgb(24, 37, 64), Color.argb(46, 59, 130, 246))
            WallpaperTheme.LIGHT -> Triple(Color.rgb(241, 245, 249), Color.rgb(226, 232, 240), Color.argb(38, 59, 130, 246))
            WallpaperTheme.AMOLED -> Triple(Color.BLACK, Color.rgb(8, 8, 12), Color.argb(28, 99, 102, 241))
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
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                bgStart, bgEnd, android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(
                width * 0.85f, height * 0.12f, width * 0.55f,
                glowColor, Color.TRANSPARENT, android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), glowPaint)

        val textPrimary = if (isLight) Color.rgb(15, 23, 42) else Color.WHITE
        val textSecondary = if (isLight) Color.argb(190, 51, 65, 85) else Color.argb(190, 203, 213, 225)
        val dayAccent = when (options.theme) {
            WallpaperTheme.LIGHT -> Color.rgb(37, 99, 235)
            WallpaperTheme.MATERIAL_YOU -> Color.rgb(
                (Color.red(options.accentColorArgb) + 90).coerceAtMost(255),
                (Color.green(options.accentColorArgb) + 90).coerceAtMost(255),
                (Color.blue(options.accentColorArgb) + 90).coerceAtMost(255),
            )
            else -> Color.rgb(147, 197, 253)
        }
        val cardFill = if (isLight) Color.argb(220, 255, 255, 255) else Color.argb(30, 255, 255, 255)
        val cardTodayFill = if (isLight) Color.argb(245, 239, 246, 255) else Color.argb(54, Color.red(dayAccent), Color.green(dayAccent), Color.blue(dayAccent))
        val cardStroke = if (isLight) Color.argb(40, 15, 23, 42) else Color.argb(36, 255, 255, 255)
        val todayStroke = Color.argb(165, Color.red(dayAccent), Color.green(dayAccent), Color.blue(dayAccent))
        val dividerColor = if (isLight) Color.argb(28, 15, 23, 42) else Color.argb(35, 255, 255, 255)
        val today = LocalDate.now()

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardFill }
        val cardTodayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardTodayFill }
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cardStroke
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val cardTodayBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = todayStroke
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = if (isVertical) 48f else 42f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = if (isVertical) 26f else 24f
        }
        val dayTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = dayAccent
            textSize = if (isVertical) 30f else 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = dividerColor
            strokeWidth = 1.5f
        }
        val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = if (isVertical) 23f else 17f
        }
        val subjectPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = if (isVertical) 26f else 19f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cancelledPaint = Paint(subjectPaint).apply {
            color = if (isLight) Color.argb(175, 220, 38, 38) else Color.argb(135, 248, 113, 113)
            isStrikeThruText = true
        }
        val roomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = if (isVertical) 22f else 17f
            textAlign = Paint.Align.RIGHT
        }
        val emptyDayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = if (isVertical) 24f else 19f
        }

        val sortedDates = lessonsByDate.keys.sorted()
        val headerSub = buildString {
            if (!studentName.isNullOrBlank()) append("$studentName · ")
            append(weekLabel)
        }

        if (isVertical) {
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
                val isToday = options.highlightToday && date == today
                val dayLessons = lessonsByDate[date].orEmpty().sortedBy { it.number }
                val cardTop = areaTop + idx * (cardHeight + gap)
                val cardBottom = cardTop + cardHeight
                val right = width - sidePad
                canvas.drawRoundRect(sidePad, cardTop, right, cardBottom, 28f, 28f, if (isToday) cardTodayPaint else cardPaint)
                canvas.drawRoundRect(sidePad, cardTop, right, cardBottom, 28f, 28f, if (isToday) cardTodayBorderPaint else cardBorderPaint)

                val dayHeader = DateFormatting.weekdayAndDate(date) + if (isToday) " · сегодня" else ""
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
                        var textStartX = sidePad + 28f
                        if (options.showTimes) {
                            canvas.drawText(DateFormatting.formatTime(lesson.startTime), textStartX, baselineY, timePaint)
                            textStartX += 84f
                        } else {
                            canvas.drawText("${lesson.number}.", textStartX, baselineY, timePaint)
                            textStartX += 38f
                        }

                        val roomReserve = if (options.showRooms && !lesson.room.isNullOrBlank()) 130f else 32f
                        val paint = if (lesson.isCancelled) cancelledPaint else subjectPaint
                        val rawName = buildString {
                            append(lesson.subjectName)
                            if (lesson.isCancelled) append(" (отм.)")
                            if (options.showTeachers && !lesson.teacherName.isNullOrBlank()) {
                                val shortT = lesson.teacherName!!.substringBefore(" ")
                                append(" · $shortT")
                            }
                        }
                        val nameShort = ellipsizeText(rawName, paint, (right - textStartX) - roomReserve)
                        canvas.drawText(nameShort, textStartX, baselineY, paint)

                        if (options.showRooms) {
                            lesson.room?.takeIf { it.isNotBlank() }?.let { room ->
                                canvas.drawText("каб. $room", right - 28f, baselineY, roomPaint)
                            }
                        }
                    }
                }
            }
            val footerPaint = Paint(subPaint).apply { textSize = 20f; textAlign = Paint.Align.CENTER }
            canvas.drawText("Гранит · ${DateFormatting.weekdayAndDate(today)}", width / 2f, height - 80f, footerPaint)
        } else {
            // Горизонтальный альбомный макет (1920×1080) с переносом длинных названий на 2 строки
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
                val isToday = options.highlightToday && date == today
                val dayLessons = lessonsByDate[date].orEmpty().sortedBy { it.number }
                val left = sidePad + idx * (colWidth + gap)
                val right = left + colWidth
                canvas.drawRoundRect(left, areaTop, right, areaBottom, 24f, 24f, if (isToday) cardTodayPaint else cardPaint)
                canvas.drawRoundRect(left, areaTop, right, areaBottom, 24f, 24f, if (isToday) cardTodayBorderPaint else cardBorderPaint)

                val dayHeader = DateFormatting.weekdayAndDate(date) + if (isToday) " ★" else ""
                canvas.drawText(ellipsizeText(dayHeader, dayTitlePaint, colWidth - 40f), left + 20f, areaTop + 44f, dayTitlePaint)
                canvas.drawLine(left + 20f, areaTop + 60f, right - 20f, areaTop + 60f, dividerPaint)

                if (dayLessons.isEmpty()) {
                    canvas.drawText("Уроков нет", left + 20f, areaTop + 108f, emptyDayPaint)
                } else {
                    val contentTop = areaTop + 74f
                    val available = areaBottom - contentTop - 20f
                    val maxRows = dayLessons.size.coerceAtMost(8)
                    val rowStep = (available / maxRows.coerceAtLeast(1)).coerceIn(70f, 108f)
                    val maxTextW = colWidth - 40f
                    dayLessons.take(maxRows).forEachIndexed { rIdx, lesson ->
                        val topY = contentTop + rIdx * rowStep
                        val paint = if (lesson.isCancelled) cancelledPaint else subjectPaint
                        val rawName = if (lesson.isCancelled) "${lesson.subjectName} (отм.)" else lesson.subjectName
                        val lines = wrapTwoLines(rawName, paint, maxTextW)
                        lines.forEachIndexed { lIdx, line ->
                            canvas.drawText(line, left + 20f, topY + 26f + lIdx * 21f, paint)
                        }
                        val metaY = topY + 26f + lines.size * 21f + 2f
                        val meta = buildString {
                            append("${lesson.number}")
                            if (options.showTimes) append(" · ${DateFormatting.formatTime(lesson.startTime)}–${DateFormatting.formatTime(lesson.endTime)}")
                            if (options.showRooms) lesson.room?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                            if (options.showTeachers) lesson.teacherName?.takeIf { it.isNotBlank() }?.let { append(" · ${it.substringBefore(" ")}") }
                        }
                        canvas.drawText(ellipsizeText(meta, timePaint, maxTextW), left + 20f, metaY, timePaint)
                        if (rIdx < maxRows - 1) {
                            canvas.drawLine(left + 20f, topY + rowStep - 6f, right - 20f, topY + rowStep - 6f, dividerPaint)
                        }
                    }
                }
            }

            val footerPaint = Paint(subPaint).apply { textSize = 18f; textAlign = Paint.Align.RIGHT }
            canvas.drawText("Гранит · ${DateFormatting.weekdayAndDate(today)}", width - sidePad, height - 28f, footerPaint)
        }

        return bitmap
    }

    /**
     * Генерирует красивую карточку оценок за период (в светлой или тёмной теме) для отправки в мессенджер.
     */
    fun exportGradeCardPng(
        context: Context,
        studentName: String?,
        periodTitle: String,
        overallAverage: Double?,
        rows: List<PdfSubjectRow>,
        darkTheme: Boolean = true,
    ): Uri {
        val width = 1080
        val rowHeight = 56
        val height = (340 + rows.size.coerceAtLeast(1) * rowHeight + 120).coerceAtLeast(720)
        val bitmap = createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgStart = if (darkTheme) Color.rgb(15, 23, 42) else Color.rgb(248, 250, 252)
        val bgEnd = if (darkTheme) Color.rgb(30, 41, 59) else Color.rgb(226, 232, 240)
        canvas.drawRect(
            0f, 0f, width.toFloat(), height.toFloat(),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), bgStart, bgEnd, android.graphics.Shader.TileMode.CLAMP)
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
            canvas.drawText(ellipsizeText(row.subjectName, rowNamePaint, 700f), 84f, y, rowNamePaint)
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
        canvas.drawText("Гранит · ${DateFormatting.weekdayAndDate(LocalDate.now())}", width / 2f, height - 40f, footerPaint)

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val themeTag = if (darkTheme) "dark" else "light"
        val file = File(dir, "granit_grades_${themeTag}_${LocalDate.now()}.png")
        FileOutputStream(file).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 95, it) }
        bitmap.recycle()
        return FileProvider.getUriForFile(context, authority(context), file)
    }

    /**
     * Устанавливает изображение по Uri на экран блокировки, рабочий стол или оба экрана.
     */
    fun setWallpaperFromUri(context: Context, uri: Uri, flags: Int): Result<Unit> = runCatching {
        val wm = android.app.WallpaperManager.getInstance(context)
        val input = context.contentResolver.openInputStream(uri)
            ?: error("Не удалось открыть файл обоев")
        input.use { stream ->
            wm.setStream(stream, null, true, flags)
        }
    }

    private fun wrapTwoLines(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (paint.measureText(text) <= maxWidth) return listOf(text)
        val words = text.split(" ").filter { it.isNotBlank() }
        if (words.size <= 1) return listOf(ellipsizeText(text, paint, maxWidth))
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
        if (line1.isEmpty()) {
            return listOf(ellipsizeText(text, paint, maxWidth))
        }
        val rest = words.drop(idx).joinToString(" ")
        return if (rest.isBlank()) {
            listOf(line1.toString())
        } else {
            listOf(line1.toString(), ellipsizeText(rest, paint, maxWidth))
        }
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
