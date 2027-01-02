package ru.granit.diary.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.Json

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
        val fileName = entryName.removePrefix(PHOTOS_PREFIX)
        if (!fileName.matches(Regex("""[a-zA-Z0-9_-]+\.(jpg|jpeg|png|webp)"""))) return null
        val target = File(rootDir, fileName)
        return target.takeIf { it.canonicalFile.parentFile == rootDir.canonicalFile }
    }

    private val manifestJson = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    internal fun collectExistingZipPhotos(backupJson: String, photoDir: File): Pair<String, List<File>> {
        val decoded = DiaryBackupManager.decode(backupJson)
        val existingPhotos = decoded.photos.mapNotNull { item ->
            val target = requireNotNull(isSafeZipEntryTarget(photoDir, PHOTOS_PREFIX + item.fileName))
            if (target.isFile) item to target else null
        }
        val effectiveJson = if (existingPhotos.size == decoded.photos.size) {
            backupJson
        } else {
            manifestJson.encodeToString(
                GranitBackupPayload.serializer(),
                decoded.copy(photos = existingPhotos.map { it.first }),
            )
        }
        return effectiveJson to existingPhotos.map { it.second }
    }

    suspend fun exportZip(
        context: Context,
        backupJson: String,
        onProgress: (percent: Int) -> Unit = {},
    ): ExportedFile {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "granit_backup_${AppClock.today.value}_${UUID.randomUUID()}.zip")
        val photoDir = File(context.filesDir, PHOTOS_DIR)
        val (effectiveJson, photos) = collectExistingZipPhotos(backupJson, photoDir)
        val jsonBytes = effectiveJson.toByteArray(Charsets.UTF_8)
        require(jsonBytes.size <= MAX_BACKUP_JSON_BYTES)
        require(jsonBytes.size + photos.sumOf { it.length() } <= MAX_TOTAL_EXTRACT_BYTES)
        onProgress(0)
        try {
            ZipOutputStream(FileOutputStream(file)).use { zip ->
                zip.putNextEntry(ZipEntry(BACKUP_JSON_ENTRY))
                zip.write(jsonBytes)
                zip.closeEntry()
                photos.forEachIndexed { index, photo ->
                    currentCoroutineContext().ensureActive()
                    zip.putNextEntry(ZipEntry(PHOTOS_PREFIX + photo.name))
                    FileInputStream(photo).use { it.copyTo(zip) }
                    zip.closeEntry()
                    onProgress((index + 1) * 100 / (photos.size + 1))
                }
            }
            onProgress(100)
            val uri = FileProvider.getUriForFile(context, ExportManager.authority(context), file)
            return ExportManager.exportedFromUri(file, uri, "application/zip", "Полный бэкап с фото (ZIP)")
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    /** Файлы временной распаковки живут только до завершения проверки и импорта. */
    suspend fun importZip(
        context: Context,
        uri: Uri,
        repository: DiaryRepository,
        studentId: String,
        onProgress: (Int) -> Unit,
    ): Result<BackupImportResult> {
        val staging = File(context.filesDir, "backup-${UUID.randomUUID()}")
        check(staging.mkdir())
        try {
            val inputSizeBytes = runCatching {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
            }.getOrNull()?.takeIf { it > 0L }
            val input = requireNotNull(context.contentResolver.openInputStream(uri))
            val (json, photos) = input.use { extractZip(it, staging, onProgress, inputSizeBytes) }
            val photoDir = File(context.filesDir, PHOTOS_DIR).apply { mkdirs() }
            return repository.importBackupJson(studentId, json, photos, photoDir)
        } finally {
            staging.deleteRecursively()
        }
    }

    private class CountingInputStream(private val delegate: InputStream) : InputStream() {
        @Volatile
        var bytesRead: Long = 0L
            private set

        override fun read(): Int = delegate.read().also { if (it >= 0) bytesRead++ }

        override fun read(b: ByteArray, off: Int, len: Int): Int =
            delegate.read(b, off, len).also { if (it > 0) bytesRead += it }
    }

    internal suspend fun extractZip(
        input: InputStream,
        staging: File,
        onProgress: (Int) -> Unit,
        totalInputBytes: Long? = null,
    ): Pair<String, Map<String, File>> {
        val countingInput = CountingInputStream(input)
        var processed = 0L
        var json: String? = null
        val photos = mutableMapOf<String, File>()
        val buffer = ByteArray(16 * 1024)
        onProgress(0)
        ZipInputStream(countingInput).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(!entry.isDirectory)
                val isJson = entry.name == BACKUP_JSON_ENTRY
                val output = if (isJson) {
                    require(json == null)
                    ByteArrayOutputStream()
                } else {
                    val target = requireNotNull(isSafeZipEntryTarget(staging, entry.name))
                    require(photos.put(target.name, target) == null)
                    FileOutputStream(target)
                }
                var entrySize = 0L
                output.use { out ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val size = zip.read(buffer)
                        if (size == -1) break
                        entrySize += size
                        processed += size
                        require(processed <= MAX_TOTAL_EXTRACT_BYTES && (!isJson || entrySize <= MAX_BACKUP_JSON_BYTES))
                        out.write(buffer, 0, size)
                    }
                }
                require(entrySize > 0)
                if (isJson) json = (output as ByteArrayOutputStream).toString(Charsets.UTF_8.name())
                zip.closeEntry()
                val pct = if (totalInputBytes != null && totalInputBytes > 0L) {
                    (countingInput.bytesRead * 100L / totalInputBytes).toInt().coerceIn(0, 99)
                } else {
                    0
                }
                onProgress(pct)
            }
        }
        val text = requireNotNull(json)
        val payload = DiaryBackupManager.decode(text)
        require(payload.photos.map { it.fileName }.toSet() == photos.keys)
        onProgress(100)
        return text to photos
    }
}
