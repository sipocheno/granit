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

    fun exportZip(context: Context, backupJson: String): ExportedFile {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "granit_backup_${LocalDate.now()}.zip")
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            zip.putNextEntry(ZipEntry(BACKUP_JSON_ENTRY))
            zip.write(backupJson.toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            LocalPhotoStore.listPhotoFiles(context).forEach { photo ->
                zip.putNextEntry(ZipEntry("$PHOTOS_PREFIX${photo.name}"))
                FileInputStream(photo).use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return ExportManager.exportedFromUri(file, uri, "application/zip", "Полный бэкап с фото (ZIP)")
    }

    /**
     * Распаковывает архив: возвращает содержимое `backup.json` (если найдено) и количество восстановленных фото.
     * Защищено от Zip Slip (`..` в именах записей).
     */
    fun extractZip(context: Context, uri: Uri): Pair<String?, Int> {
        val photosDir = File(context.filesDir, PHOTOS_DIR).apply { mkdirs() }
        val canonicalRoot = photosDir.canonicalPath + File.separator
        var jsonText: String? = null
        var restoredPhotos = 0
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    if (!entry.isDirectory) {
                        when {
                            name == BACKUP_JSON_ENTRY -> {
                                jsonText = zip.readBytes().toString(Charsets.UTF_8)
                            }
                            name.startsWith(PHOTOS_PREFIX) -> {
                                val fileName = File(name).name
                                val target = File(photosDir, fileName)
                                if (target.canonicalPath.startsWith(canonicalRoot)) {
                                    FileOutputStream(target).use { out -> zip.copyTo(out) }
                                    restoredPhotos++
                                }
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
        }
        return jsonText to restoredPhotos
    }
}
