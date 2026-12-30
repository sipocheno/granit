package ru.granit.diary.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Упаковка и распаковка полного резервного архива `.granit-backup.zip` (`backup.json` + локальные фото).
 */
object BackupZipHelper {
    private const val BACKUP_JSON_ENTRY = "backup.json"
    private const val PHOTOS_PREFIX = "photos/"
    private const val PHOTOS_DIR = "personal_attachments"
    private const val MAX_BACKUP_JSON_BYTES = 16 * 1024 * 1024L
    private const val MAX_TOTAL_EXTRACT_BYTES = 250 * 1024 * 1024L

    internal fun isSafeZipEntryTarget(rootDir: File, entryName: String): File? {
        if (!entryName.startsWith(PHOTOS_PREFIX)) return null
        val fileName = File(entryName).name
        if (fileName.isBlank() || fileName == "." || fileName == "..") return null
        val canonicalRoot = rootDir.canonicalPath + File.separator
        val target = File(rootDir, fileName)
        return target.takeIf { it.canonicalPath.startsWith(canonicalRoot) }
    }

    fun exportZip(
        context: Context,
        backupJson: String,
        onProgress: (percent: Int) -> Unit = {},
    ): ExportedFile {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "granit_backup_${AppClock.today.value}.zip")
        val photos = LocalPhotoStore.listPhotoFiles(context)
        val totalItems = 1 + photos.size
        var done = 0
        onProgress(0)
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            zip.putNextEntry(ZipEntry(BACKUP_JSON_ENTRY))
            zip.write(backupJson.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            done++
            onProgress(((done * 100) / totalItems).coerceIn(0, 100))

            photos.forEach { photo ->
                zip.putNextEntry(ZipEntry("$PHOTOS_PREFIX${photo.name}"))
                FileInputStream(photo).use { it.copyTo(zip) }
                zip.closeEntry()
                done++
                onProgress(((done * 100) / totalItems).coerceIn(0, 100))
            }
        }
        onProgress(100)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return ExportManager.exportedFromUri(file, uri, "application/zip", "Полный бэкап с фото (ZIP)")
    }

    /**
     * Распаковывает архив: возвращает содержимое `backup.json` (если найдено) и количество восстановленных фото.
     * Защищено от Zip Slip (`..` в именах записей).
     */
    fun extractZip(
        context: Context,
        uri: Uri,
        onProgress: (percent: Int) -> Unit = {},
    ): Pair<String?, Int> {
        val photosDir = File(context.filesDir, PHOTOS_DIR).apply { mkdirs() }
        val totalSize = try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        } catch (_: Exception) {
            -1L
        }
        var processedBytes = 0L
        var lastPct = -1
        var jsonText: String? = null
        var restoredPhotos = 0
        val copyBuf = ByteArray(16 * 1024)
        onProgress(0)
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    if (!entry.isDirectory) {
                        when {
                            name == BACKUP_JSON_ENTRY -> {
                                val out = java.io.ByteArrayOutputStream()
                                var entryBytes = 0L
                                while (true) {
                                    val r = zip.read(copyBuf)
                                    if (r == -1) break
                                    entryBytes += r
                                    processedBytes += r
                                    check(entryBytes <= MAX_BACKUP_JSON_BYTES && processedBytes <= MAX_TOTAL_EXTRACT_BYTES) {
                                        "Превышен допустимый размер архива бэкапа"
                                    }
                                    out.write(copyBuf, 0, r)
                                }
                                jsonText = out.toString(Charsets.UTF_8.name())
                            }
                            name.startsWith(PHOTOS_PREFIX) -> {
                                val target = isSafeZipEntryTarget(photosDir, name)
                                if (target != null) {
                                    FileOutputStream(target).use { out ->
                                        while (true) {
                                            val r = zip.read(copyBuf)
                                            if (r == -1) break
                                            processedBytes += r
                                            if (processedBytes > MAX_TOTAL_EXTRACT_BYTES) {
                                                out.close()
                                                target.delete()
                                                error("Превышен допустимый размер архива бэкапа")
                                            }
                                            out.write(copyBuf, 0, r)
                                        }
                                    }
                                    restoredPhotos++
                                }
                            }
                        }
                        if (totalSize > 0L) {
                            val pct = ((processedBytes * 100L) / totalSize).toInt().coerceIn(0, 99)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
        }
        onProgress(100)
        return jsonText to restoredPhotos
    }
}
