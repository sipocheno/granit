package ru.granit.diary.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Сохранение экспортированных файлов на устройство (MediaStore на Android 10+ / Downloads на старых версиях)
 * и очистка устаревших временных кэшей.
 */
object FileSaveHelper {
    fun readText(context: Context, uri: Uri, maxBytes: Int): String {
        val input = requireNotNull(context.contentResolver.openInputStream(uri))
        return input.use { stream ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                require(output.size() + count <= maxBytes) { "Файл слишком большой" }
                output.write(buffer, 0, count)
            }
            output.toString(Charsets.UTF_8.name())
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

    fun pruneOldCache(context: Context, maxAgeDays: Int = 7): Int {
        val cutoffMillis = System.currentTimeMillis() - maxAgeDays * 24L * 60L * 60L * 1000L
        var removed = 0
        listOf("exports", "attachments", "updates").forEach { sub ->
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
}
