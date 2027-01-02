package ru.granit.diary.provider.spb.api

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.prepareGet
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.contract.DiaryResult
import ru.granit.diary.core.model.contract.DownloadedFile
import ru.granit.diary.core.model.contract.PortalAttachmentDownloader
import ru.granit.diary.core.model.contract.PortalIds
import ru.granit.diary.core.model.contract.SessionStorage
import ru.granit.diary.provider.spb.session.SessionExpiredDetector
import ru.granit.diary.provider.spb.session.SpbCookieRotator
import ru.granit.diary.provider.spb.session.SpbSessionConfig

/**
 * Загрузчик вложений ДЗ с портала FileKit (dnevnik2.petersburgedu.ru)
 * с передачей авторизационных кук и скользящим обновлением Set-Cookie.
 */
class SpbFileDownloader internal constructor(
    private val sessionStorage: SessionStorage,
    private val httpClient: HttpClient,
) : PortalAttachmentDownloader {
    constructor(sessionStorage: SessionStorage) : this(
        sessionStorage = sessionStorage,
        httpClient = defaultClient(),
    )
    override suspend fun download(url: String, fallbackName: String): DiaryResult<DownloadedFile> {
        val session = sessionStorage.getSession()
            ?: return DiaryResult.Failure(DiaryError.SessionExpired)
        if (session.isDemoMode) {
            return DiaryResult.Failure(DiaryError.Unknown("Скачивание вложений недоступно в демо-режиме"))
        }
        if (session.resolvedProviderId != PortalIds.SPB || session.cookies.isEmpty()) {
            return DiaryResult.Failure(DiaryError.SessionExpired)
        }
        val targetUrl = portalUrl(url)
            ?: return DiaryResult.Failure(DiaryError.Unknown("Вложение находится за пределами портала"))
        val (response, bytes) = try {
            when (val result = requestFile(targetUrl)) {
                is DiaryResult.Failure -> return result
                is DiaryResult.Success -> result.data
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: OversizedResponse) {
            return DiaryResult.Failure(DiaryError.Unknown("Вложение превышает 32 МБ"))
        } catch (_: IOException) {
            return DiaryResult.Failure(DiaryError.NetworkUnavailable)
        } catch (_: Exception) {
            return DiaryResult.Failure(DiaryError.Unknown("Не удалось скачать вложение"))
        }

        val contentType = response.headers[HttpHeaders.ContentType]
        if (response.status.value !in 200..299) {
            val detected = SessionExpiredDetector.detectHttpError(
                statusCode = response.status.value,
                locationHeader = response.headers[HttpHeaders.Location],
                contentType = contentType,
                bodyPreview = "",
            )
            return DiaryResult.Failure(detected ?: DiaryError.Unknown("Не удалось скачать файл (HTTP ${response.status.value})"))
        }
        if (contentType?.contains("text/html", ignoreCase = true) == true) {
            val preview = bytes.copyOf(minOf(bytes.size, 4096)).toString(Charsets.UTF_8)
            val detected = SessionExpiredDetector.detectHttpError(
                statusCode = response.status.value,
                locationHeader = response.headers[HttpHeaders.Location],
                contentType = contentType,
                bodyPreview = preview,
            )
            return DiaryResult.Failure(detected ?: DiaryError.SessionExpired)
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

    private suspend fun requestFile(initialUrl: HttpUrl): DiaryResult<Pair<HttpResponse, ByteArray>> {
        var url = initialUrl
        repeat(MAX_REDIRECTS + 1) {
            val session = sessionStorage.getSession()
                ?: return DiaryResult.Failure(DiaryError.SessionExpired)
            if (session.resolvedProviderId != PortalIds.SPB || session.cookies.isEmpty()) {
                return DiaryResult.Failure(DiaryError.SessionExpired)
            }
            val headers = SpbSessionConfig.buildDefaultHeaders(session.cookies, session.userAgent)
            val (response, bytes) = httpClient.prepareGet(url.toString()) {
                headers.forEach { (key, value) ->
                    if (key != HttpHeaders.Accept) header(key, value)
                }
                header(HttpHeaders.Accept, "*/*")
            }.execute { response ->
                val bytes = if (response.status.value in 200..299) response.readBoundedBytes(MAX_FILE_BYTES) else byteArrayOf()
                response to bytes
            }
            SpbCookieRotator.persist(sessionStorage, session, response.headers.getAll(HttpHeaders.SetCookie).orEmpty())
            if (response.status.value !in 300..399) return DiaryResult.Success(response to bytes)
            val location = response.headers[HttpHeaders.Location]
            val error = SessionExpiredDetector.detectHttpError(response.status.value, location, null, "")
            if (error != null) return DiaryResult.Failure(error)
            url = portalUrl(location.orEmpty(), url)
                ?: return DiaryResult.Failure(DiaryError.Unknown("Недопустимый адрес перенаправления"))
        }
        return DiaryResult.Failure(DiaryError.Unknown("Слишком много перенаправлений"))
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
        private const val MAX_REDIRECTS = 5
        private const val MAX_FILE_BYTES = 32 * 1024 * 1024L
        private val portal = SpbSessionConfig.BASE_URL.toHttpUrl()

        internal fun portalUrl(value: String, base: HttpUrl = portal): HttpUrl? {
            if (value.isBlank()) return null
            return base.resolve(value)?.takeIf {
                it.isHttps && it.host == portal.host && it.port == portal.port &&
                    it.username.isEmpty() && it.password.isEmpty()
            }
        }

        fun defaultClient(): HttpClient = HttpClient(OkHttp) {
            followRedirects = false
            expectSuccess = false
            engine {
                config {
                    followRedirects(false)
                    followSslRedirects(false)
                    connectTimeout(15, TimeUnit.SECONDS)
                    readTimeout(30, TimeUnit.SECONDS)
                }
            }
        }
    }
}
