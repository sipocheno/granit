package ru.granit.diary.sync

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.granit.diary.core.model.contract.DiaryResult
import ru.granit.diary.core.model.contract.PortalAuthConfig
import ru.granit.diary.core.model.contract.PortalRegistry
import ru.granit.diary.core.model.contract.SessionStorage

/**
 * Однократный тихий рефреш кук активного портала через скрытый WebView,
 * если SSO-куки ещё активны в CookieManager.
 * После получения новых кук выполняет лёгкий проверочный запрос `checkSession()`,
 * чтобы не скрывать баннер повторного входа, если сессия всё равно невалидна.
 */
class SilentEsiaRefresher(
    private val context: Context,
    private val sessionStorage: SessionStorage,
    private val portalRegistry: PortalRegistry,
) {
    private val refreshMutex = Mutex()

    @Volatile
    private var lastAttemptMillis: Long = 0L

    @Volatile
    private var lastResult: Boolean = false

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun tryRefresh(): Boolean {
        val session = sessionStorage.getSession() ?: return false
        if (session.isDemoMode) return false
        val provider = portalRegistry.getOrDefault(session.resolvedProviderId)
        if (!provider.descriptor.capabilities.supportsSilentRefresh) return false
        val authConfig = provider.authConfig ?: return false

        val requestStartedAt = System.currentTimeMillis()
        return refreshMutex.withLock {
            val now = System.currentTimeMillis()
            if (lastAttemptMillis >= requestStartedAt) {
                return@withLock lastResult
            }
            if (now - lastAttemptMillis < COOLDOWN_MS) return@withLock false
            lastAttemptMillis = now

            val newCookies = loadSilently(authConfig)
            val refreshed = if (!newCookies.isNullOrEmpty() && newCookies != session.cookies) {
                val previous = session
                sessionStorage.saveSession(
                    session.copy(
                        cookies = session.cookies + newCookies,
                        updatedAtEpochMillis = System.currentTimeMillis(),
                    ),
                )
                if (provider.descriptor.capabilities.supportsSessionCheck) {
                    val valid = provider.remoteSource.checkSession() is DiaryResult.Success
                    if (!valid) {
                        sessionStorage.saveSession(previous)
                        false
                    } else {
                        true
                    }
                } else {
                    true
                }
            } else {
                false
            }
            lastResult = refreshed
            refreshed
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun loadSilently(authConfig: PortalAuthConfig): Map<String, String>? =
        suspendCancellableCoroutine { cont ->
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
                        if (cont.isActive) cont.resume(result)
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
                webView.settings.userAgentString = authConfig.defaultUserAgent
                webView.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        if (url == null) return
                        val lower = url.lowercase()
                        val isPortal = url.startsWith(authConfig.baseUrl)
                        val isInteractiveRedirect = authConfig.interactiveRedirectHosts.any { it in lower }
                        val isLogin = authConfig.authFlowMarkers.any { it in lower }
                        if (isPortal && !isLogin) {
                            val rawCookie = cookieManager.getCookie(authConfig.baseUrl).orEmpty()
                            val parsed = rawCookie.split(";")
                                .mapNotNull { part ->
                                    val idx = part.indexOf('=')
                                    if (idx <= 0) return@mapNotNull null
                                    part.substring(0, idx).trim() to part.substring(idx + 1).trim()
                                }
                                .toMap()
                            finish(parsed.takeIf { it.isNotEmpty() })
                        } else if (isInteractiveRedirect) {
                            finish(null)
                        }
                    }

                    override fun onReceivedSslError(
                        view: WebView?,
                        handler: android.webkit.SslErrorHandler?,
                        error: android.net.http.SslError?,
                    ) {
                        handler?.cancel()
                        finish(null)
                    }

                    override fun onRenderProcessGone(
                        view: WebView?,
                        detail: android.webkit.RenderProcessGoneDetail?,
                    ): Boolean {
                        finish(null)
                        return true
                    }
                }
                webView.loadUrl(authConfig.baseUrl)
            }
        }

    private companion object {
        const val TIMEOUT_MS = 10_000L
        const val COOLDOWN_MS = 15 * 60_000L
    }
}
