package ru.granit.diary.provider.spb

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.contract.SessionCredentials
import ru.granit.diary.provider.contract.InMemorySessionStorage
import ru.granit.diary.provider.spb.api.SpbApiClient
import ru.granit.diary.provider.spb.api.SpbFileDownloader
import ru.granit.diary.provider.spb.session.SpbCookieRotator
import ru.granit.diary.provider.spb.session.SpbSessionConfig

class SpbNetworkSafetyTest {
    private val session = SessionCredentials(cookies = mapOf("test" to "a"))
    private val storage = InMemorySessionStorage()
    private val date = LocalDate.of(2026, 9, 1)

    @Test
    fun rejectsExternalAndInsecureAttachmentUrls() {
        val base = SpbSessionConfig.BASE_URL
        assertEquals("$base/files/a.pdf", SpbFileDownloader.portalUrl("/files/a.pdf").toString())
        assertNull(SpbFileDownloader.portalUrl("https://example.invalid/a"))
        assertNull(SpbFileDownloader.portalUrl("//example.invalid/a"))
        assertNull(SpbFileDownloader.portalUrl("$base.example.invalid/a"))
        assertNull(SpbFileDownloader.portalUrl(base.replace("https", "http")))
        assertNull(SpbFileDownloader.portalUrl("$base:8080/a"))
    }

    @Test
    fun lateResponseCannotReplaceAnotherSession() = runBlocking {
        storage.saveSession(session)
        val next = session.copy(cookies = mapOf("test" to "b"))
        storage.saveSession(next)
        SpbCookieRotator.persist(storage, session, listOf("test=c"))
        assertTrue(storage.getSession() == next)
        storage.clearSession()
        SpbCookieRotator.persist(storage, next, listOf("test=d"))
        assertNull(storage.getSession())
    }

    @Test
    fun concurrentRotationsFromSameSnapshotPreserveBothCookies() = runBlocking {
        val initial = SessionCredentials(cookies = mapOf("jwt" to "1", "sso" to "1"))
        storage.saveSession(initial)
        coroutineScope {
            val first = async { SpbCookieRotator.persist(storage, initial, listOf("jwt=2")) }
            val second = async { SpbCookieRotator.persist(storage, initial, listOf("sso=2")) }
            assertTrue(first.await())
            assertTrue(second.await())
        }
        assertFalse(SpbCookieRotator.persist(storage, initial, listOf("jwt=stale")))
        val updated = storage.getSession()
        assertEquals("2", updated?.cookies?.get("jwt"))
        assertEquals("2", updated?.cookies?.get("sso"))
    }

    @Test
    fun failureOnSecondPageRejectsWholeHomeworkSnapshot() = runBlocking {
        storage.saveSession(session)
        val pages = mutableListOf<String?>()
        val client = HttpClient(OkHttp) {
            expectSuccess = false
            engine {
                config {
                    addInterceptor { chain ->
                        val request = chain.request()
                        val page = request.url.queryParameter("p_page")
                        pages += page
                        val body = """{"data":{"total_pages":2,"items":[{"date":"01.09.2026","task_name":"Задание"}]}}"""
                        Response.Builder()
                            .request(request)
                            .protocol(Protocol.HTTP_1_1)
                            .code(if (page == "1") 200 else 503)
                            .message("test")
                            .body(body.toResponseBody())
                            .build()
                    }
                }
            }
        }
        client.use {
            val result = SpbApiClient(storage, client).fetchHomework("student", date, date)
            assertIs<DiaryError.PortalMaintenance>(result.errorOrNull())
            assertEquals(listOf<String?>("1", "2"), pages)
        }
    }

    @Test
    fun retriesOnceWhenSessionCookiesWereUpdatedConcurrently() = runBlocking {
        val stale = SessionCredentials(cookies = mapOf("token" to "old"))
        val fresh = SessionCredentials(cookies = mapOf("token" to "new"))
        storage.saveSession(stale)
        var calls = 0
        val client = HttpClient(OkHttp) {
            expectSuccess = false
            engine {
                config {
                    addInterceptor { chain ->
                        val request = chain.request()
                        calls++
                        if (calls == 1) {
                            runBlocking { storage.saveSession(fresh) }
                            Response.Builder()
                                .request(request)
                                .protocol(Protocol.HTTP_1_1)
                                .code(401)
                                .message("Unauthorized")
                                .body("{}".toResponseBody())
                                .build()
                        } else {
                            assertTrue(request.header("Cookie")?.contains("token=new") == true)
                            Response.Builder()
                                .request(request)
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .body("""{"data":{"total_pages":1,"items":[]}}""".toResponseBody())
                                .build()
                        }
                    }
                }
            }
        }
        client.use {
            val result = SpbApiClient(storage, client).fetchHomework("student", date, date)
            assertTrue(result.isSuccess)
            assertEquals(2, calls)
        }
    }
}
