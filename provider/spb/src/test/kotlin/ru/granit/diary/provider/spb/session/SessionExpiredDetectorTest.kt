package ru.granit.diary.provider.spb.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import ru.granit.diary.core.model.contract.DiaryError

class SessionExpiredDetectorTest {
    @Test
    fun `portal origin requires exact host scheme and port`() {
        val auth = ru.granit.diary.core.model.contract.PortalAuthConfig("https://example.org", "", "")
        assertTrue(auth.isPortalUrl("https://EXAMPLE.org:443/path"))
        for (url in listOf("https://example.org.invalid", "https://example.org:8443", "http://example.org", "https://user@example.org")) {
            assertFalse(auth.isPortalUrl(url))
        }
    }


    @Test
    fun `detects 401 and 403 as session expired`() {
        assertEquals(DiaryError.SessionExpired, SessionExpiredDetector.detectHttpError(401, null, "application/json", ""))
        assertEquals(DiaryError.SessionExpired, SessionExpiredDetector.detectHttpError(403, null, "application/json", ""))
    }

    @Test
    fun `detects ESIA redirect as session expired`() {
        val error = SessionExpiredDetector.detectHttpError(
            statusCode = 302,
            locationHeader = "https://esia.gosuslugi.ru/aas/oauth2/ac",
            contentType = "text/html",
            bodyPreview = "",
        )
        assertEquals(DiaryError.SessionExpired, error)
    }

    @Test
    fun `detects login html page even with HTTP 200`() {
        val error = SessionExpiredDetector.detectHttpError(
            statusCode = 200,
            locationHeader = null,
            contentType = "text/html; charset=utf-8",
            bodyPreview = "<!DOCTYPE html><html><body>Вход через ЕСИА</body></html>",
        )
        assertEquals(DiaryError.SessionExpired, error)
    }

    @Test
    fun `detects 503 as portal maintenance`() {
        val error = SessionExpiredDetector.detectHttpError(503, null, "text/plain", "Service unavailable")
        assertEquals(DiaryError.PortalMaintenance, error)
    }

    @Test
    fun `detects maintenance html page as portal maintenance not session expired`() {
        val error = SessionExpiredDetector.detectHttpError(
            statusCode = 200,
            locationHeader = null,
            contentType = "text/html; charset=utf-8",
            bodyPreview = "<!DOCTYPE html><html><body>На портале ведутся технические работы</body></html>",
        )
        assertEquals(DiaryError.PortalMaintenance, error)
    }

    @Test
    fun `detects 500 html page with login link as portal maintenance`() {
        val error = SessionExpiredDetector.detectHttpError(
            statusCode = 500,
            locationHeader = null,
            contentType = "text/html; charset=utf-8",
            bodyPreview = "<!DOCTYPE html><html><body><a action=\"/login\">Ошибка сервера</a></body></html>",
        )
        assertEquals(DiaryError.PortalMaintenance, error)
    }

    @Test
    fun `detects 403 maintenance html 429 and maintenance redirect as portal maintenance`() {
        val forbiddenMaintenance = SessionExpiredDetector.detectHttpError(
            statusCode = 403,
            locationHeader = null,
            contentType = "text/html; charset=utf-8",
            bodyPreview = "<!DOCTYPE html><html><body>Ведутся технические работы</body></html>",
        )
        assertEquals(DiaryError.PortalMaintenance, forbiddenMaintenance)
        assertEquals(
            DiaryError.PortalMaintenance,
            SessionExpiredDetector.detectHttpError(429, null, "application/json", "{}"),
        )
        assertEquals(
            DiaryError.PortalMaintenance,
            SessionExpiredDetector.detectHttpError(302, "/maintenance", "text/html", ""),
        )
    }

    @Test
    fun `normal JSON 200 returns no error`() {
        val error = SessionExpiredDetector.detectHttpError(200, null, "application/json", "{\"data\":{}}")
        assertNull(error)
    }
}
