package ru.granit.diary.feature.settings

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import ru.granit.diary.data.BackupZipHelper
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.data.ExportManager
import ru.granit.diary.data.ExportedFile
import ru.granit.diary.data.LocalPhotoStore
import ru.granit.diary.data.NotesMarkdownExporter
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
                appContext.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            } catch (_: Exception) {
                null
            }
        }
        if (text.isNullOrBlank()) return "Не удалось прочитать файл бэкапа"
        val res = withContext(Dispatchers.IO) {
            repository.importBackupJson(studentId, text)
        }
        WidgetUpdater.refreshAll(appContext)
        return res.fold(
            onSuccess = { count -> "Восстановлено записей: $count" },
            onFailure = { "Файл бэкапа повреждён или имеет неверный формат" },
        )
    }

    suspend fun exportBackupZip(
        studentId: String,
        onProgress: (Int) -> Unit,
    ): ExportedFile = withContext(Dispatchers.IO) {
        val json = repository.exportBackupJson(studentId)
        BackupZipHelper.exportZip(appContext, json, onProgress)
    }

    suspend fun importBackupZipFromUri(
        studentId: String,
        uri: Uri,
        onProgress: (Int) -> Unit,
    ): Pair<String, Pair<Int, Long>> {
        val (jsonText, photosRestored) = withContext(Dispatchers.IO) {
            try {
                BackupZipHelper.extractZip(appContext, uri, onProgress)
            } catch (_: Exception) {
                null to 0
            }
        }
        if (jsonText.isNullOrBlank()) {
            val stats = withContext(Dispatchers.IO) { LocalPhotoStore.storageSummary(appContext) }
            return "Архив не содержит backup.json или повреждён" to stats
        }
        val res = withContext(Dispatchers.IO) {
            repository.importBackupJson(studentId, jsonText)
        }
        repository.pruneMissingAttachments()
        val stats = withContext(Dispatchers.IO) { LocalPhotoStore.storageSummary(appContext) }
        WidgetUpdater.refreshAll(appContext)
        val message = res.fold(
            onSuccess = { count -> "Восстановлено записей: $count · фото: $photosRestored" },
            onFailure = { "Файл бэкапа повреждён или имеет неверный формат" },
        )
        return message to stats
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
                    repository.importLessonNotes(notes)
                    "Импортировано заметок: ${notes.size}"
                }
            },
            onFailure = { "Не удалось прочитать файл заметок Markdown" },
        )
    }

    suspend fun cleanupOrphanedPhotos(): Pair<Int, Pair<Int, Long>> {
        val prunedDb = repository.pruneMissingAttachments()
        val referenced = repository.observeAllPersonalAttachments()
            .firstOrNull().orEmpty()
            .map { it.localPath }
            .toSet()
        val removed = withContext(Dispatchers.IO) {
            LocalPhotoStore.deleteOrphanedPhotos(appContext, referenced)
        }
        val stats = withContext(Dispatchers.IO) { LocalPhotoStore.storageSummary(appContext) }
        return (removed + prunedDb) to stats
    }
}
