package ru.granit.diary.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import ru.granit.diary.BuildConfig

data class AppUpdateInfo(
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val htmlUrl: String,
    val sha256Url: String? = null,
) {
    val hasSha256: Boolean get() = !sha256Url.isNullOrBlank()
}

data class DownloadedUpdate(
    val uri: Uri,
    val sha256Verified: Boolean,
)

@Serializable
private data class GithubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("body") val body: String? = null,
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("assets") val assets: List<GithubAssetDto> = emptyList(),
)

@Serializable
private data class GithubAssetDto(
    @SerialName("name") val name: String = "",
    @SerialName("size") val size: Long = 0L,
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
)

/**
 * Проверка, скачивание и проверка целостности (SHA-256) последнего `app-release.apk`
 * напрямую из GitHub Releases. Использует стандартный `HttpURLConnection`.
 */
object UpdateChecker {
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/sipocheno/granit/releases/latest"
    private const val PREFERRED_ASSET = "app-release.apk"
    private const val MAX_REDIRECTS = 5
    const val AUTO_CHECK_INTERVAL_MS = 12 * 60 * 60_000L

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Сравнивает версии формата `v0.1.4` и `0.1.3`. Возвращает `true`, если [remote] строго новее [current].
     */
    fun isNewerVersion(remote: String, current: String): Boolean {
        val r = parseParts(remote)
        val c = parseParts(current)
        val maxLen = maxOf(r.size, c.size)
        for (i in 0 until maxLen) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }

    private fun parseParts(raw: String): List<Int> = raw
        .trim()
        .removePrefix("v")
        .removePrefix("V")
        .substringBefore("-")
        .substringBefore("+")
        .split(".")
        .mapNotNull { it.toIntOrNull() }

    fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Извлекает первый 64-символьный hex-хеш из файла формата `sha256sum`. */
    fun parseSha256Text(raw: String): String? =
        raw.trim()
            .lineSequence()
            .firstOrNull()
            ?.trim()
            ?.split(Regex("\\s+"))
            ?.firstOrNull()
            ?.lowercase()
            ?.takeIf { it.length == 64 && it.all { ch -> ch in '0'..'9' || ch in 'a'..'f' } }

    private fun openConnectionFollowingRedirects(
        startUrl: String,
        accept: String? = null,
        userAgent: String,
    ): HttpURLConnection {
        var currentUrl = startUrl
        repeat(MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 60_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", userAgent)
                if (accept != null) setRequestProperty("Accept", accept)
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    error("Пустой заголовок редиректа (HTTP $code)")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        error("Слишком много редиректов при загрузке")
    }

    suspend fun checkLatest(currentVersion: String = BuildConfig.VERSION_NAME): Result<AppUpdateInfo?> =
        withContext(Dispatchers.IO) {
            try {
                val conn = openConnectionFollowingRedirects(
                    startUrl = LATEST_RELEASE_API,
                    accept = "application/vnd.github+json",
                    userAgent = "GranitDiary/$currentVersion",
                )
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        error("HTTP $code")
                    }
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val release = json.decodeFromString<GithubReleaseDto>(body)
                    if (!isNewerVersion(release.tagName, currentVersion)) {
                        return@withContext Result.success(null)
                    }
                    val apkAsset = release.assets.firstOrNull { it.name.equals(PREFERRED_ASSET, ignoreCase = true) }
                        ?: release.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
                        ?: return@withContext Result.success(null)
                    val shaAsset = release.assets.firstOrNull {
                        it.name.equals("${apkAsset.name}.sha256", ignoreCase = true)
                    }
                    Result.success(
                        AppUpdateInfo(
                            versionName = release.tagName.removePrefix("v").removePrefix("V"),
                            tagName = release.tagName,
                            releaseNotes = release.body.orEmpty().trim(),
                            apkUrl = apkAsset.browserDownloadUrl,
                            apkSizeBytes = apkAsset.size,
                            htmlUrl = release.htmlUrl,
                            sha256Url = shaAsset?.browserDownloadUrl,
                        ),
                    )
                } finally {
                    conn.disconnect()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    private fun fetchExpectedSha256(shaUrl: String): String? {
        val conn = openConnectionFollowingRedirects(
            startUrl = shaUrl,
            userAgent = "GranitDiary/${BuildConfig.VERSION_NAME}",
        )
        return try {
            if (conn.responseCode !in 200..299) return null
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseSha256Text(text)
        } finally {
            conn.disconnect()
        }
    }

    suspend fun downloadApk(
        context: Context,
        update: AppUpdateInfo,
        onProgress: (percent: Int) -> Unit,
    ): Result<DownloadedUpdate> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val targetFile = File(dir, "granit-${update.versionName}.apk")
        try {
            val expectedSha = update.sha256Url?.let { fetchExpectedSha256(it) }
            dir.listFiles()?.forEach { if (it.isFile && it != targetFile) it.delete() }

            val conn = openConnectionFollowingRedirects(
                startUrl = update.apkUrl,
                userAgent = "GranitDiary/${BuildConfig.VERSION_NAME}",
            )
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("Не удалось скачать обновление (HTTP $code)")
                }
                val total = conn.contentLengthLong.takeIf { it > 0L } ?: update.apkSizeBytes
                var downloaded = 0L
                var lastReported = -1
                conn.inputStream.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (total > 0L) {
                                val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                if (pct != lastReported) {
                                    lastReported = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
            val sha256Verified = if (expectedSha != null) {
                val actualSha = computeSha256Hex(targetFile)
                if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                    targetFile.delete()
                    error("Контрольная сумма SHA-256 не совпала")
                }
                true
            } else {
                false
            }
            onProgress(100)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", targetFile)
            Result.success(DownloadedUpdate(uri = uri, sha256Verified = sha256Verified))
        } catch (e: CancellationException) {
            if (targetFile.exists()) targetFile.delete()
            throw e
        } catch (t: Throwable) {
            if (targetFile.exists()) targetFile.delete()
            Result.failure(t)
        }
    }

    /**
     * Запускает системный установщик APK или открывает разрешение «Установка неизвестных приложений».
     * Возвращает `true`, если установщик запущен; `false`, если пользователя перенаправили в настройки разрешения.
     */
    fun launchInstaller(context: Context, apkUri: Uri): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = "package:${context.packageName}".toUri()
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(permIntent)
            return false
        }
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return true
    }
}
