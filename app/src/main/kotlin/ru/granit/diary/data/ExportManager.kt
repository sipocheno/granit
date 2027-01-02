package ru.granit.diary.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import ru.granit.diary.core.model.calculator.GradeDistribution
import ru.granit.diary.core.model.contract.DownloadedFile
import ru.granit.diary.core.model.entity.Lesson

enum class WallpaperTheme(val label: String) {
    DARK("Тёмная"),
    LIGHT("Светлая"),
    AMOLED("AMOLED"),
    AMOLED_GOLD("AMOLED Gold"),
    MATERIAL_YOU("Material You"),
    GRUVBOX_DARK("Gruvbox Dark"),
    GRUVBOX_LIGHT("Gruvbox Light"),
    MONOSPACE_SLATE("Графит"),
    WARM_PAPER("Бумага"),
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
 * Фасад экспорта расписания (.ics), сводки оценок (PDF), карточек, обоев ([ScheduleWallpaperRenderer]),
 * JSON-бэкапа, сохранения на устройство ([FileSaveHelper]) и открытия вложений через FileProvider.
 */
object ExportManager {

    fun authority(context: Context): String = "${context.packageName}.fileprovider"

    fun buildIcsContent(lessons: List<Lesson>, studentName: String? = null): String =
        IcsExporter.buildIcsContent(lessons, studentName)

    fun saveToDevice(context: Context, exported: ExportedFile): String? =
        FileSaveHelper.saveToDevice(context, exported)

    fun pruneOldCache(context: Context, maxAgeDays: Int = 7): Int =
        FileSaveHelper.pruneOldCache(context, maxAgeDays)

    fun exportedFromUri(file: File, uri: Uri, mimeType: String, title: String): ExportedFile =
        ExportedFile(
            file = file,
            uri = uri,
            mimeType = mimeType,
            fileName = file.name,
            title = title,
            isImage = mimeType.startsWith("image/", ignoreCase = true),
        )

    fun exportScheduleToIcs(context: Context, lessons: List<Lesson>, studentName: String?): ExportedFile =
        IcsExporter.exportToFile(context, lessons, studentName)

    fun exportBackupJson(context: Context, json: String): ExportedFile {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "granit_backup_${AppClock.today.value}_${java.util.UUID.randomUUID()}.json")
        file.writeText(json, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, authority(context), file)
        return exportedFromUri(file, uri, "application/json", "Бэкап «Гранита» (JSON)")
    }

    fun exportGradesPdf(
        context: Context,
        studentName: String?,
        periodTitle: String,
        overallAverage: Double?,
        roundingThreshold: Double,
        distribution: GradeDistribution,
        rows: List<PdfSubjectRow>,
    ): ExportedFile = GradesPdfExporter.exportToFile(
        context, studentName, periodTitle, overallAverage, roundingThreshold, distribution, rows,
    )

    fun saveAttachmentToCache(context: Context, file: DownloadedFile): Pair<Uri, String> {
        val saved = saveAttachmentToFile(context, file)
        return saved.second to saved.third
    }

    fun saveAttachmentToFile(context: Context, file: DownloadedFile): Triple<File, Uri, String> {
        val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
        val out = File.createTempFile("attachment-", ".${file.fileName.substringAfterLast('.', "bin")}", dir)
        try {
            out.writeBytes(file.bytes)
        } catch (e: Exception) {
            out.delete()
            throw e
        }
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
    ): ExportedFile {
        val width = 1080
        val height = 720
        val bitmap = createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                Color.rgb(20, 29, 48), Color.rgb(33, 52, 86),
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 48f, 48f, bgPaint)
        val whiteTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 48f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(200, 220, 230, 250); textSize = 28f }
        val bigNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 112f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(185, 200, 214, 240); textSize = 24f }
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(38, 255, 255, 255) }

        canvas.drawText(title, 64f, 96f, whiteTitle)
        canvas.drawText(subtitle, 64f, 140f, mutedPaint)
        canvas.drawRoundRect(64f, 190f, 520f, 410f, 32f, 32f, cardPaint)
        canvas.drawText("Средний балл", 96f, 242f, labelPaint)
        canvas.drawText(averageText, 96f, 368f, bigNumPaint)
        canvas.drawRoundRect(556f, 190f, 1016f, 290f, 24f, 24f, cardPaint)
        canvas.drawText("Качество знаний", 588f, 228f, labelPaint)
        canvas.drawText(qualityText, 588f, 270f, Paint(whiteTitle).apply { textSize = 36f })
        canvas.drawRoundRect(556f, 310f, 1016f, 410f, 24f, 24f, cardPaint)
        canvas.drawText("Серия хороших оценок", 588f, 348f, labelPaint)
        canvas.drawText(streakText, 588f, 390f, Paint(whiteTitle).apply { textSize = 36f })
        canvas.drawRoundRect(64f, 446f, 1016f, 608f, 32f, 32f, cardPaint)
        canvas.drawText("Распределение оценок", 96f, 492f, labelPaint)
        val total = distribution.total.coerceAtLeast(1).toFloat()
        var cursorX = 96f
        val fullW = 888f
        buildList {
            add(distribution.count5 to Color.rgb(34, 197, 94))
            add(distribution.count4 to Color.rgb(59, 130, 246))
            add(distribution.count3 to Color.rgb(234, 179, 8))
            add(distribution.count2 to Color.rgb(239, 68, 68))
            if (distribution.count1 > 0) add(distribution.count1 to Color.rgb(127, 29, 29))
        }.forEach { (count, col) ->
            if (count > 0) {
                val segW = fullW * (count / total)
                canvas.drawRect(cursorX, 516f, cursorX + segW, 548f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col })
                cursorX += segW
            }
        }
        val distLine = buildString {
            append("5: ${distribution.count5}     4: ${distribution.count4}     3: ${distribution.count3}     2: ${distribution.count2}")
            if (distribution.count1 > 0) append("     1: ${distribution.count1}")
        }
        canvas.drawText(distLine, 96f, 586f, mutedPaint)
        canvas.drawText("Дневник «Гранит» · ${DateFormatting.weekdayAndDate(AppClock.today.value)}", 64f, 672f, labelPaint)

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "granit_summary_${AppClock.today.value}_${java.util.UUID.randomUUID()}.png")
        try {
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 95, it) }
        } finally {
            bitmap.recycle()
        }
        val uri = FileProvider.getUriForFile(context, authority(context), file)
        return exportedFromUri(file, uri, "image/png", "Карточка итогов (PNG)")
    }

    fun exportScheduleImagePng(
        context: Context,
        lessonsByDate: Map<LocalDate, List<Lesson>>,
        studentName: String?,
        weekLabel: String,
        orientation: ScheduleImageOrientation,
    ): ExportedFile = ScheduleWallpaperRenderer.exportToFile(
        context, lessonsByDate, studentName, weekLabel, WallpaperOptions(orientation = orientation),
    )

    fun exportScheduleImagePng(
        context: Context,
        lessonsByDate: Map<LocalDate, List<Lesson>>,
        studentName: String?,
        weekLabel: String,
        options: WallpaperOptions,
    ): ExportedFile = ScheduleWallpaperRenderer.exportToFile(
        context, lessonsByDate, studentName, weekLabel, options,
    )

    fun renderScheduleWallpaperBitmap(
        lessonsByDate: Map<LocalDate, List<Lesson>>,
        studentName: String?,
        weekLabel: String,
        options: WallpaperOptions,
    ): Bitmap = ScheduleWallpaperRenderer.renderBitmap(lessonsByDate, studentName, weekLabel, options)

    fun exportGradeCardPng(
        context: Context,
        studentName: String?,
        periodTitle: String,
        overallAverage: Double?,
        rows: List<PdfSubjectRow>,
        darkTheme: Boolean = true,
    ): ExportedFile = GradeCardRenderer.renderToFile(
        context, studentName, periodTitle, overallAverage, rows, darkTheme,
    )

    fun setWallpaperFromUri(context: Context, uri: Uri, flags: Int): Result<Unit> = runCatching {
        val wm = android.app.WallpaperManager.getInstance(context)
        val input = context.contentResolver.openInputStream(uri)
            ?: error("Не удалось открыть файл обоев")
        input.use { stream -> wm.setStream(stream, null, true, flags) }
    }

    internal fun ellipsizeText(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) end--
        return text.substring(0, end.coerceAtLeast(1)) + "…"
    }

    internal suspend fun downloadAndOpenAttachment(
        appContext: Context,
        repository: DiaryRepository,
        attachment: ru.granit.diary.core.model.entity.Attachment,
        onPreview: (ru.granit.diary.ui.components.PreviewableAttachment) -> Unit,
    ) {
        try {
            when (val res = repository.downloadAttachment(attachment.url, attachment.title)) {
                is ru.granit.diary.core.model.contract.DiaryResult.Success -> {
                    val (file, uri, mime) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        saveAttachmentToFile(appContext, res.data)
                    }
                    val preview = ru.granit.diary.ui.components.PreviewableAttachment(res.data.fileName, file, uri, mime)
                    if (preview.isPdf || preview.isImage) {
                        onPreview(preview)
                    } else if (!openUri(appContext, uri, mime)) {
                        android.widget.Toast.makeText(
                            appContext,
                            "Не найдено приложение для открытия файла",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                is ru.granit.diary.core.model.contract.DiaryResult.Failure -> {
                    val msg = when (val e = res.error) {
                        ru.granit.diary.core.model.contract.DiaryError.SessionExpired -> "Сессия истекла — войдите заново"
                        ru.granit.diary.core.model.contract.DiaryError.NetworkUnavailable -> "Нет подключения к сети"
                        is ru.granit.diary.core.model.contract.DiaryError.Unknown -> e.message ?: "Не удалось скачать файл"
                        else -> "Не удалось скачать файл"
                    }
                    android.widget.Toast.makeText(appContext, msg, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            android.widget.Toast.makeText(appContext, "Не удалось сохранить вложение", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
}
