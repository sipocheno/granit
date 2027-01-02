package ru.granit.diary.feature.settings

import android.content.Context
import android.net.Uri
import ru.granit.diary.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import ru.granit.diary.data.BackupImportResult
import kotlinx.coroutines.withContext
import ru.granit.diary.data.BackupZipHelper
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.data.ExportManager
import ru.granit.diary.data.ExportedFile
import ru.granit.diary.data.LocalPhotoStore
import ru.granit.diary.data.NotesMarkdownExporter
import ru.granit.diary.sync.LessonAlarmScheduler
import ru.granit.diary.sync.LessonNoteReminderScheduler
import ru.granit.diary.widget.WidgetUpdater

/**
 * Координатор резервного копирования (JSON/ZIP с фото), импорта Markdown-заметок и очистки осиротевших фото.
 */
internal class BackupCoordinator(
    private val appContext: Context,
    private val repository: DiaryRepository,
) {
    suspend fun exportBackupJson(studentId: String): ExportedFile = withContext(Dispatchers.IO) {
        val json = repository.exportBackupJson(studentId)
        ExportManager.exportBackupJson(appContext, json)
    }

    suspend fun importBackupJsonFromUri(studentId: String, uri: Uri): String {
        val text = withContext(Dispatchers.IO) {
            try {
                ru.granit.diary.data.FileSaveHelper.readText(appContext, uri, 16 * 1024 * 1024)
            } catch (_: Exception) {
                null
            }
        }
        if (text.isNullOrBlank()) return "Не удалось прочитать файл бэкапа"
        val res = withContext(Dispatchers.IO) {
            repository.importBackupJson(studentId, text)
        }
        if (res.isSuccess) {
            rescheduleAfterImport()
            WidgetUpdater.refreshAll(appContext)
        }
        return res.fold(
            onSuccess = { importMessage(it) },
            onFailure = { "Файл повреждён, устарел или принадлежит другому ученику" },
        )
    }

    suspend fun exportBackupZip(
        studentId: String,
        onProgress: (Int) -> Unit,
    ): ExportedFile = withContext(Dispatchers.IO) {
        val json = repository.exportBackupJson(studentId, includePhotos = true)
        BackupZipHelper.exportZip(appContext, json, onProgress)
    }

    suspend fun importBackupZipFromUri(
        studentId: String,
        uri: Uri,
        onProgress: (Int) -> Unit,
    ): Pair<String, Pair<Int, Long>> = withContext(Dispatchers.IO) {
        val result = try {
            BackupZipHelper.importZip(appContext, uri, repository, studentId, onProgress)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
        if (result.isSuccess) {
            rescheduleAfterImport()
            WidgetUpdater.refreshAll(appContext)
        }
        val message = result.fold(
            onSuccess = { importMessage(it) },
            onFailure = { "Архив повреждён, устарел или принадлежит другому ученику" },
        )
        message to LocalPhotoStore.storageSummary(appContext)
    }

    private suspend fun rescheduleAfterImport() {
        LessonAlarmScheduler.scheduleNext(appContext)
        val now = System.currentTimeMillis()
        repository.getNotesWithReminders().forEach { note ->
            val triggerAt = note.reminderAtEpochMillis ?: return@forEach
            if (triggerAt > now) {
                LessonNoteReminderScheduler.schedule(
                    context = appContext,
                    lessonId = note.lessonId,
                    text = note.text,
                    triggerAtMillis = triggerAt,
                )
            }
        }
    }

    private fun importMessage(result: BackupImportResult): String = buildString {
        append("Восстановлено записей: ${result.records}")
        if (result.photos > 0) append(" · фото: ${result.photos}")
        if (result.skipped > 0) append(appContext.getString(R.string.backup_skipped, result.skipped))
        if (!result.settingsRestored) append(" · настройки не восстановлены")
    }

    suspend fun importNotesMarkdownFromUri(uri: Uri): String {
        val res = withContext(Dispatchers.IO) {
            NotesMarkdownExporter.readFromUri(appContext, uri)
        }
        return res.fold(
            onSuccess = { notes ->
                if (notes.isEmpty()) {
                    "В файле Markdown не найдено заметок"
                } else {
                    val count = repository.importLessonNotes(notes)
                    "Импортировано заметок: $count · пропущено: ${notes.size - count}"
                }
            },
            onFailure = { "Не удалось прочитать файл заметок Markdown" },
        )
    }

    suspend fun cleanupOrphanedPhotos(): Pair<Int, Pair<Int, Long>> {
        val prunedDb = repository.pruneMissingAttachments()
        val referenced = repository.referencedPhotoPaths()
        val removed = withContext(Dispatchers.IO) {
            LocalPhotoStore.deleteOrphanedPhotos(appContext, referenced)
        }
        val stats = withContext(Dispatchers.IO) { LocalPhotoStore.storageSummary(appContext) }
        return (removed + prunedDb) to stats
    }
}
