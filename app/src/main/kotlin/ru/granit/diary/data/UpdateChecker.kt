package ru.granit.diary.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 20_000
    internal const val MAX_API_JSON_BYTES = 1 * 1024 * 1024
    internal const val MAX_SHA256_BYTES = 4 * 1024
    internal const val MAX_APK_BYTES = 150L * 1024 * 1024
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

    internal fun requireHttpsUrl(rawUrl: String): URL {
        val url = URL(rawUrl)
        if (!url.protocol.equals("https", ignoreCase = true)) {
            error("Разрешены только защищённые HTTPS-адреса")
        }
        return url
    }

    internal fun resolveRedirectUrl(baseUrl: URL, location: String): URL =
        requireHttpsUrl(URL(baseUrl, location).toString())

    internal fun readBoundedBytes(
        input: InputStream,
        maxBytes: Int,
        ensureActive: () -> Unit = {},
    ): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(minOf(8 * 1024, maxBytes).coerceAtLeast(1))
        var total = 0
        while (true) {
            ensureActive()
            val read = input.read(buffer)
            if (read == -1) break
            if (read > maxBytes - total) {
                error("Ответ сервера превышает допустимый размер ($maxBytes байт)")
            }
            output.write(buffer, 0, read)
            total += read
        }
        return output.toByteArray()
    }

    private fun openConnectionFollowingRedirects(
        startUrl: String,
        accept: String? = null,
        userAgent: String,
        activeConnection: AtomicReference<HttpURLConnection?>? = null,
        ensureActive: () -> Unit = {},
    ): HttpURLConnection {
        var currentUrl = requireHttpsUrl(startUrl)
        repeat(MAX_REDIRECTS + 1) { hop ->
            ensureActive()
            val conn = (currentUrl.openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", userAgent)
                if (accept != null) setRequestProperty("Accept", accept)
            }
            activeConnection?.set(conn)
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                    activeConnection?.compareAndSet(conn, null)
                    conn.disconnect()
                    if (hop == MAX_REDIRECTS) {
                        error("Слишком много редиректов при загрузке")
                    }
                    if (location.isNullOrBlank()) {
                        error("Пустой заголовок редиректа (HTTP $code)")
                    }
                    currentUrl = resolveRedirectUrl(currentUrl, location)
                } else {
                    return conn
                }
            } catch (e: Exception) {
                activeConnection?.compareAndSet(conn, null)
                conn.disconnect()
                throw e
            }
        }
        error("Слишком много редиректов при загрузке")
    }

    private suspend fun <T> withCancellableConnection(
        startUrl: String,
        accept: String? = null,
        userAgent: String,
        block: (HttpURLConnection, () -> Unit) -> T,
    ): T {
        val activeConn = AtomicReference<HttpURLConnection?>(null)
        val context = currentCoroutineContext()
        val ensureActive = { context.ensureActive() }
        val handle = context[Job]?.invokeOnCompletion { cause ->
            if (cause !is CancellationException) return@invokeOnCompletion
            val conn = activeConn.getAndSet(null) ?: return@invokeOnCompletion
            Thread {
                try {
                    conn.disconnect()
                } catch (_: Exception) {
                }
            }.apply {
                isDaemon = true
                start()
            }
        }
        return try {
            val conn = openConnectionFollowingRedirects(
                startUrl = startUrl,
                accept = accept,
                userAgent = userAgent,
                activeConnection = activeConn,
                ensureActive = ensureActive,
            )
            ensureActive()
            block(conn, ensureActive)
        } finally {
            handle?.dispose()
            activeConn.getAndSet(null)?.let { conn ->
                try {
                    conn.disconnect()
                } catch (_: Exception) {
                }
            }
        }
    }

    suspend fun checkLatest(currentVersion: String = BuildConfig.VERSION_NAME): Result<AppUpdateInfo?> =
        withContext(Dispatchers.IO) {
            try {
                withCancellableConnection(
                    startUrl = LATEST_RELEASE_API,
                    accept = "application/vnd.github+json",
                    userAgent = "GranitDiary/$currentVersion",
                ) { conn, ensureActive ->
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        error("HTTP $code")
                    }
                    val body = conn.inputStream.use { input ->
                        readBoundedBytes(input, MAX_API_JSON_BYTES, ensureActive)
                    }.toString(Charsets.UTF_8)
                    val release = json.decodeFromString<GithubReleaseDto>(body)
                    if (!isNewerVersion(release.tagName, currentVersion)) {
                        return@withCancellableConnection Result.success(null)
                    }
                    val apkAsset = release.assets.firstOrNull { it.name.equals(PREFERRED_ASSET, ignoreCase = true) }
                        ?: return@withCancellableConnection Result.success(null)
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
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Exception) {
                currentCoroutineContext().ensureActive()
                Result.failure(t)
            }
        }

    private suspend fun fetchExpectedSha256(shaUrl: String): String? =
        withCancellableConnection(
            startUrl = shaUrl,
            userAgent = "GranitDiary/${BuildConfig.VERSION_NAME}",
        ) { conn, ensureActive ->
            if (conn.responseCode !in 200..299) return@withCancellableConnection null
            val text = conn.inputStream.use { input ->
                readBoundedBytes(input, MAX_SHA256_BYTES, ensureActive)
            }.toString(Charsets.UTF_8)
            parseSha256Text(text)
        }

    suspend fun downloadApk(
        context: Context,
        update: AppUpdateInfo,
        onProgress: (percent: Int) -> Unit,
    ): Result<DownloadedUpdate> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val targetFile = File(dir, "granit-${java.util.UUID.randomUUID()}.apk")
        try {
            if (update.apkSizeBytes > MAX_APK_BYTES) {
                error("Файл обновления превышает допустимый размер (150 МБ)")
            }
            val expectedSha = update.sha256Url?.let { fetchExpectedSha256(it) }
                ?: error("Не удалось получить контрольную сумму SHA-256")
            currentCoroutineContext().ensureActive()
            dir.listFiles()?.forEach { if (it.isFile && it != targetFile) it.delete() }

            withCancellableConnection(
                startUrl = update.apkUrl,
                userAgent = "GranitDiary/${BuildConfig.VERSION_NAME}",
            ) { conn, ensureActive ->
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("Не удалось скачать обновление (HTTP $code)")
                }
                val contentLength = conn.contentLengthLong
                if (contentLength > MAX_APK_BYTES) {
                    error("Файл обновления превышает допустимый размер (150 МБ)")
                }
                val total = contentLength.takeIf { it > 0L } ?: update.apkSizeBytes
                var downloaded = 0L
                var lastReported = -1
                conn.inputStream.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            if (read > MAX_APK_BYTES - downloaded) {
                                error("Файл обновления превышает допустимый размер (150 МБ)")
                            }
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (total > 0L && total <= MAX_APK_BYTES) {
                                val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                if (pct != lastReported) {
                                    lastReported = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            val actualSha = computeSha256Hex(targetFile)
            currentCoroutineContext().ensureActive()
            check(actualSha.equals(expectedSha, ignoreCase = true)) { "Контрольная сумма SHA-256 не совпала" }
            onProgress(100)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", targetFile)
            Result.success(DownloadedUpdate(uri = uri, sha256Verified = true))
        } catch (e: CancellationException) {
            if (targetFile.exists()) targetFile.delete()
            throw e
        } catch (t: Exception) {
            if (targetFile.exists()) targetFile.delete()
            currentCoroutineContext().ensureActive()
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
