package ru.granit.diary.sync

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import ru.granit.diary.core.model.contract.SessionStorage
import ru.granit.diary.provider.spb.session.SpbSessionConfig

/**
 * Однократный тихий рефреш кук портала через скрытый WebView,
 * если SSO-куки Госуслуг ещё активны в CookieManager.
 * Не обходит аутентификацию и не повторяется при неудаче (cooldown 15 минут).
 */
class SilentEsiaRefresher(
    private val context: Context,
    private val sessionStorage: SessionStorage,
) {
    private val inProgress = AtomicBoolean(false)
    @Volatile
    private var lastAttemptMillis: Long = 0L

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun tryRefresh(): Boolean {
        val session = sessionStorage.getSession() ?: return false
        if (session.isDemoMode) return false
        val now = System.currentTimeMillis()
        if (now - lastAttemptMillis < COOLDOWN_MS) return false
        if (!inProgress.compareAndSet(false, true)) return false
        lastAttemptMillis = now

        return try {
            val newCookies = loadSilently()
            if (!newCookies.isNullOrEmpty() && newCookies != session.cookies) {
                sessionStorage.saveSession(
                    session.copy(
                        cookies = session.cookies + newCookies,
                        updatedAtEpochMillis = System.currentTimeMillis(),
                    ),
                )
                true
            } else {
                false
            }
        } finally {
            inProgress.set(false)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun loadSilently(): Map<String, String>? = suspendCancellableCoroutine { cont ->
        val mainHandler = Handler(Looper.getMainLooper())
        val finished = AtomicBoolean(false)

        mainHandler.post {
            val webView = try {
                WebView(context.applicationContext)
            } catch (_: Throwable) {
                if (finished.compareAndSet(false, true)) cont.resume(null)
                return@post
            }

            fun finish(result: Map<String, String>?) {
                if (finished.compareAndSet(false, true)) {
                    mainHandler.removeCallbacksAndMessages(null)
                    try {
                        webView.stopLoading()
                        webView.destroy()
                    } catch (_: Throwable) {
                    }
                    cont.resume(result)
                }
            }

            cont.invokeOnCancellation {
                mainHandler.post { finish(null) }
            }

            mainHandler.postDelayed({ finish(null) }, TIMEOUT_MS)

            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            webView.settings.javaScriptEnabled = true
            webView.settings.domStorageEnabled = true
            webView.settings.userAgentString = SpbSessionConfig.DEFAULT_USER_AGENT
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    if (url == null) return
                    val isPortal = url.startsWith(SpbSessionConfig.BASE_URL)
                    val isLogin = "/login" in url || "/auth" in url || "esia.gosuslugi.ru" in url
                    if (isPortal && !isLogin) {
                        val rawCookie = cookieManager.getCookie(SpbSessionConfig.BASE_URL).orEmpty()
                        val parsed = rawCookie.split(";")
                            .mapNotNull { part ->
                                val idx = part.indexOf('=')
                                if (idx <= 0) return@mapNotNull null
                                part.substring(0, idx).trim() to part.substring(idx + 1).trim()
                            }
                            .toMap()
                        finish(parsed.takeIf { it.isNotEmpty() })
                    } else if ("esia.gosuslugi.ru" in url) {
                        // Требуется интерактивный вход — не ждём таймаут
                        finish(null)
                    }
                }
            }
            webView.loadUrl(SpbSessionConfig.BASE_URL)
        }
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
        const val COOLDOWN_MS = 15 * 60_000L
    }
}
