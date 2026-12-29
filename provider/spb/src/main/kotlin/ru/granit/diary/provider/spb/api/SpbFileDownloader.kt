package ru.granit.diary.provider.spb.api

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.readRawBytes
import io.ktor.http.HttpHeaders
import java.io.IOException
import java.util.concurrent.TimeUnit
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.contract.DiaryResult
import ru.granit.diary.core.model.contract.SessionStorage
import ru.granit.diary.provider.spb.session.SessionExpiredDetector
import ru.granit.diary.provider.spb.session.SpbSessionConfig

data class DownloadedFile(
    val fileName: String,
    val contentType: String?,
    val bytes: ByteArray,
)

/**
 * Загрузчик вложений ДЗ с портала FileKit (dnevnik2.petersburgedu.ru)
 * с передачей авторизационных кук и скользящим обновлением Set-Cookie.
 */
class SpbFileDownloader internal constructor(
    private val sessionStorage: SessionStorage,
    private val httpClient: HttpClient,
) {
    constructor(sessionStorage: SessionStorage) : this(
        sessionStorage = sessionStorage,
        httpClient = defaultClient(),
    )
    suspend fun download(url: String, fallbackName: String): DiaryResult<DownloadedFile> {
        val session = sessionStorage.getSession()
            ?: return DiaryResult.Failure(DiaryError.SessionExpired)
        if (session.isDemoMode) {
            return DiaryResult.Failure(DiaryError.Unknown("Скачивание вложений недоступно в демо-режиме"))
        }
        if (session.cookies.isEmpty()) {
            return DiaryResult.Failure(DiaryError.SessionExpired)
        }
        val targetUrl = when {
            url.startsWith("https://") || url.startsWith("http://") -> url
            url.startsWith("/") -> "${SpbSessionConfig.BASE_URL}$url"
            else -> "${SpbSessionConfig.BASE_URL}/$url"
        }
        val response = try {
            val headers = SpbSessionConfig.buildDefaultHeaders(session.cookies, session.userAgent)
            httpClient.get(targetUrl) {
                headers.forEach { (k, v) ->
                    if (!k.equals("Accept", ignoreCase = true)) header(k, v)
                }
                header("Accept", "*/*")
            }
        } catch (_: IOException) {
            return DiaryResult.Failure(DiaryError.NetworkUnavailable)
        } catch (t: Throwable) {
            return DiaryResult.Failure(DiaryError.Unknown(t.message))
        }

        persistRotatedCookies(response.headers.getAll(HttpHeaders.SetCookie).orEmpty())

        val contentType = response.headers[HttpHeaders.ContentType]
        if (response.status.value == 401 || response.status.value == 403 ||
            response.status.value in 300..399 && response.headers[HttpHeaders.Location]?.contains("login") == true
        ) {
            return DiaryResult.Failure(DiaryError.SessionExpired)
        }
        if (response.status.value !in 200..299) {
            val detected = SessionExpiredDetector.detectHttpError(
                statusCode = response.status.value,
                locationHeader = response.headers[HttpHeaders.Location],
                contentType = contentType,
                bodyPreview = "",
            )
            return DiaryResult.Failure(detected ?: DiaryError.Unknown("Не удалось скачать файл (HTTP ${response.status.value})"))
        }

        val bytes = try {
            response.readRawBytes()
        } catch (_: IOException) {
            return DiaryResult.Failure(DiaryError.NetworkUnavailable)
        }
        val disposition = response.headers[HttpHeaders.ContentDisposition]
        val resolvedName = extractFileName(disposition) ?: fallbackName.ifBlank { "attachment" }
        return DiaryResult.Success(
            DownloadedFile(
                fileName = sanitizeFileName(resolvedName),
                contentType = contentType?.substringBefore(";")?.trim(),
                bytes = bytes,
            ),
        )
    }

    private suspend fun persistRotatedCookies(setCookieHeaders: List<String>) {
        if (setCookieHeaders.isEmpty()) return
        val current = sessionStorage.getSession() ?: return
        if (current.isDemoMode) return
        val updates = mutableMapOf<String, String>()
        for (rawHeader in setCookieHeaders) {
            val pair = rawHeader.substringBefore(";").trim()
            val eqIdx = pair.indexOf('=')
            if (eqIdx <= 0) continue
            val name = pair.substring(0, eqIdx).trim()
            val value = pair.substring(eqIdx + 1).trim().trim('"')
            if (name.isEmpty() || value.isEmpty()) continue
            val lower = value.lowercase()
            if (lower == "deleted" || lower == "null" || lower == "none") continue
            if (current.cookies[name] != value) updates[name] = value
        }
        if (updates.isNotEmpty()) {
            sessionStorage.saveSession(
                current.copy(
                    cookies = current.cookies + updates,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                ),
            )
        }
    }

    private fun extractFileName(disposition: String?): String? {
        if (disposition.isNullOrBlank()) return null
        val utf8Match = Regex("""filename\*=UTF-8''([^;]+)""", RegexOption.IGNORE_CASE).find(disposition)
        if (utf8Match != null) {
            return runCatching {
                java.net.URLDecoder.decode(utf8Match.groupValues[1].trim(), Charsets.UTF_8.name())
            }.getOrNull()
        }
        val plainMatch = Regex("""filename="?([^";]+)"?""", RegexOption.IGNORE_CASE).find(disposition)
        return plainMatch?.groupValues?.get(1)?.trim()
    }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().ifBlank { "attachment" }

    companion object {
        fun defaultClient(): HttpClient = HttpClient(OkHttp) {
            followRedirects = true
            expectSuccess = false
            engine {
                config {
                    connectTimeout(15, TimeUnit.SECONDS)
                    readTimeout(30, TimeUnit.SECONDS)
                }
            }
        }
    }
}
