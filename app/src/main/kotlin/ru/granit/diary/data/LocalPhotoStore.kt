package ru.granit.diary.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.granit.diary.core.storage.db.entity.PersonalAttachmentEntity
import ru.granit.diary.ui.components.PreviewableAttachment

/**
 * Копирует выбранные пользователем фото во внутреннее хранилище приложения,
 * чтобы они оставались доступны офлайн даже после перемещения исходника в галерее.
 */
object LocalPhotoStore {
    private const val DIR_NAME = "personal_attachments"

    suspend fun copyFromUriAsync(context: Context, uri: Uri): Pair<String, String>? =
        withContext(Dispatchers.IO) { copyFromUri(context, uri) }

    fun copyFromUri(context: Context, uri: Uri): Pair<String, String>? = try {
        val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
        val displayName = resolveDisplayName(context, uri)
            ?.takeIf { it.isNotBlank() }
            ?: "Фото_${System.currentTimeMillis()}.jpg"
        val ext = displayName.substringAfterLast('.', "jpg").lowercase()
            .takeIf { it in setOf("jpg", "jpeg", "png", "webp") }
            ?: "jpg"
        val target = File(dir, "${UUID.randomUUID()}.$ext")
        val input = context.contentResolver.openInputStream(uri) ?: return null
        input.use { src ->
            FileOutputStream(target).use { dst ->
                src.copyTo(dst)
            }
        }
        target.absolutePath to displayName
    } catch (_: Exception) {
        null
    }

    fun deleteFile(localPath: String) {
        try {
            File(localPath).delete()
        } catch (_: Exception) {
        }
    }

    /** Возвращает количество локальных фото и их общий размер в байтах. */
    fun storageSummary(context: Context): Pair<Int, Long> {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.isDirectory) return 0 to 0L
        val files = dir.listFiles()?.filter { it.isFile }.orEmpty()
        return files.size to files.sumOf { it.length() }
    }

    /** Удаляет файлы фото, на которые больше нет ссылок в `personal_attachments`. */
    fun deleteOrphanedPhotos(context: Context, referencedPaths: Set<String>): Int {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.isDirectory) return 0
        var removed = 0
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.absolutePath !in referencedPaths && file.delete()) {
                removed++
            }
        }
        return removed
    }

    fun listPhotoFiles(context: Context): List<File> {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles()?.filter { it.isFile }.orEmpty()
    }

    fun toPreviewable(context: Context, entity: PersonalAttachmentEntity): PreviewableAttachment? {
        val file = File(entity.localPath)
        if (!file.exists()) return null
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val mime = when (file.extension.lowercase()) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }
        return PreviewableAttachment(
            fileName = entity.displayName,
            localFile = file,
            uri = uri,
            mimeType = mime,
        )
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } catch (_: Exception) {
        null
    }
}
