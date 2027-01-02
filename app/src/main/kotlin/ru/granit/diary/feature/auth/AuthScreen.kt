package ru.granit.diary.feature.auth

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.TextButton
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.granit.diary.R
import ru.granit.diary.core.model.contract.PortalAuthConfig
import ru.granit.diary.core.model.contract.PortalDescriptor
import ru.granit.diary.core.model.entity.Student

@Composable
fun AuthScreen(
    viewModel: AuthViewModel,
    pickStudentOnly: Boolean = false,
    onAuthenticated: () -> Unit,
    onCancel: (() -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    val restoreSessionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            pendingRestoreUri = uri
        }
    }

    LaunchedEffect(pickStudentOnly) {
        if (pickStudentOnly) {
            viewModel.openStudentPickerFromExisting()
        }
    }

    LaunchedEffect(state.isCompleted) {
        if (state.isCompleted) {
            viewModel.consumeCompletion()
            onAuthenticated()
        }
    }

    when (state.step) {
        AuthStep.WELCOME -> WelcomeContent(
            portals = state.availablePortals,
            selectedPortalId = state.selectedPortalId,
            onSelectPortal = viewModel::selectPortal,
            isLoading = state.isLoading,
            errorMessage = state.errorMessage,
            onEsiaClick = { viewModel.openEsiaLogin(state.selectedPortalId) },
            onRestoreSessionClick = { restoreSessionLauncher.launch(arrayOf("*/*")) },
            onDemoClick = viewModel::enterDemoMode,
            onBack = onCancel,
        )
        AuthStep.WEB_LOGIN -> {
            val config = state.activeAuthConfig
            if (config != null) {
                PortalWebViewContent(
                    authConfig = config,
                    portalName = state.availablePortals.firstOrNull { it.id == state.selectedPortalId }?.shortName
                        ?: stringResource(R.string.auth_webview_title),
                    onBack = viewModel::backToWelcome,
                    onCookiesCaptured = viewModel::onCookiesCaptured,
                )
            } else {
                LaunchedEffect(Unit) { viewModel.backToWelcome() }
            }
        }
        AuthStep.STUDENT_PICKER -> StudentPickerContent(
            students = state.students,
            isLoading = state.isLoading,
            errorMessage = state.errorMessage,
            onSelectStudent = viewModel::selectStudent,
            onBack = {
                if (pickStudentOnly && onCancel != null) onCancel() else viewModel.backToWelcome()
            },
        )
    }

    pendingRestoreUri?.let { uri ->
        val passwordState = rememberTextFieldState()
        val password = passwordState.text.toString()
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            title = { Text(stringResource(R.string.ui_vosstanovlenie_sessii)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.ui_vvedite_parol_ukazannyy_pri_eksporte),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedSecureTextField(
                        state = passwordState,
                        label = { Text(stringResource(R.string.ui_parol)) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    state.errorMessage?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.restoreSessionFromUri(uri, password) { success ->
                            if (success) pendingRestoreUri = null
                        }
                    },
                    enabled = password.length >= 4 && !state.isLoading,
                ) { Text(stringResource(R.string.ui_vosstanovit)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreUri = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun WelcomeContent(
    portals: List<PortalDescriptor>,
    selectedPortalId: String,
    onSelectPortal: (String) -> Unit,
    isLoading: Boolean,
    errorMessage: String?,
    onEsiaClick: () -> Unit,
    onRestoreSessionClick: () -> Unit,
    onDemoClick: () -> Unit,
    onBack: (() -> Unit)?,
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                if (onBack != null) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.School,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(38.dp),
                    )
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    text = stringResource(R.string.auth_title),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(12.dp))
                val activePortal = portals.firstOrNull { it.id == selectedPortalId }
                Text(
                    text = activePortal?.let {
                        "Быстрый доступ к оценкам, расписанию и домашним заданиям портала «${it.displayName}» — без посредников и лишних серверов."
                    } ?: stringResource(R.string.auth_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(28.dp))

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = stringResource(R.string.auth_privacy_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (portals.size > 1) {
                    Spacer(Modifier.height(16.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        portals.forEach { portal ->
                            val isSelected = portal.id == selectedPortalId
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectPortal(portal.id) },
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                    Text(
                                        text = portal.displayName,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                    Text(
                                        text = portal.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                if (errorMessage != null) {
                    Spacer(Modifier.height(16.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val authButtonText = portals.firstOrNull { it.id == selectedPortalId }?.authButtonLabel
                    ?: stringResource(R.string.auth_esia_button)
                Button(
                    onClick = onEsiaClick,
                    enabled = !isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        text = authButtonText,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                }

                TextButton(
                    onClick = onRestoreSessionClick,
                    enabled = !isLoading,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.ui_vosstanovit_sessiyu_iz_fayla))
                }

                if (ru.granit.diary.di.DemoSourceProvider.isAvailable) {
                    FilledTonalButton(
                        onClick = onDemoClick,
                        enabled = !isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Text(
                                text = stringResource(R.string.auth_demo_button),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PortalWebViewContent(
    authConfig: PortalAuthConfig,
    portalName: String,
    onBack: () -> Unit,
    onCookiesCaptured: (Map<String, String>, String, () -> Boolean) -> Unit,
) {
    var isPageLoading by remember { mutableStateOf(true) }
    var captured by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    val sslError = stringResource(R.string.auth_ssl_error)
    val rendererError = stringResource(R.string.auth_renderer_gone)
    var rendererGone by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(portalName) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (isPageLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            loadError?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                loadError = null
                                if (rendererGone) {
                                    rendererGone = false
                                    captured = false
                                    isPageLoading = true
                                } else {
                                    webViewRef?.reload()
                                }
                            },
                        ) { Text(stringResource(R.string.ui_povtorit)) }
                    }
                }
            }
            if (rendererGone) return@Column
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                onRelease = { view ->
                    if (webViewRef === view) webViewRef = null
                    view.destroy()
                },
                factory = { ctx ->
                    val cookieManager = CookieManager.getInstance()
                    cookieManager.setAcceptCookie(true)
                    WebView(ctx).apply {
                        webViewRef = this
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.userAgentString = authConfig.defaultUserAgent
                        cookieManager.setAcceptThirdPartyCookies(this, true)
                        val ua = settings.userAgentString

                        webViewClient = object : WebViewClient() {
                            private var failedSslUrl: String? = null
                            private var visitedEsia = false
                            private var retriedLogin = false

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                val host = url?.let { Uri.parse(it).host }
                                if (authConfig.interactiveRedirectHosts.any { it.equals(host, ignoreCase = true) }) {
                                    visitedEsia = true
                                }
                                isPageLoading = true
                                failedSslUrl = null
                                loadError = null
                            }

                            private fun tryCaptureCookies(url: String?) {
                                if (url == null || captured || isPageLoading || loadError != null) return
                                val lowerUrl = url.lowercase()
                                val isPortalHost = authConfig.isPortalUrl(url)
                                val isAuthFlow = authConfig.authFlowMarkers.any { it in lowerUrl }
                                if (!isPortalHost || isAuthFlow) return
                                val path = Uri.parse(url).path.orEmpty().lowercase()
                                if (!visitedEsia && authConfig.appSectionMarkers.none { it in path }) return

                                cookieManager.flush()
                                val rawCookie = cookieManager.getCookie(authConfig.baseUrl).orEmpty()
                                val parsed = rawCookie.split(";")
                                    .mapNotNull { part ->
                                        val idx = part.indexOf('=')
                                        if (idx <= 0) return@mapNotNull null
                                        part.substring(0, idx).trim() to part.substring(idx + 1).trim()
                                    }
                                    .toMap()
                                // Ждём реальные авторизационные куки портала, чтобы не захватить промежуточные куки до завершения входа
                                val hasAuthCookie = authConfig.authCookieMarkers.isNotEmpty() &&
                                    parsed.any { (key, value) ->
                                        val k = key.lowercase()
                                        value.isNotBlank() && k in authConfig.authCookieMarkers
                                    }
                                if (hasAuthCookie) {
                                    captured = true
                                    onCookiesCaptured(parsed, ua) {
                                        val webView = webViewRef
                                        if (webView == null || retriedLogin) {
                                            false
                                        } else {
                                            retriedLogin = true
                                            captured = false
                                            if (webView.url == url && !isPageLoading) {
                                                visitedEsia = false
                                                isPageLoading = true
                                                webView.loadUrl(authConfig.loginUrl)
                                            } else {
                                                tryCaptureCookies(webView.url)
                                            }
                                            true
                                        }
                                    }
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                if (url != view?.url || loadError != null) return
                                isPageLoading = false
                                failedSslUrl = null
                                tryCaptureCookies(url)
                            }

                            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                super.doUpdateVisitedHistory(view, url, isReload)
                                if (url == view?.url) tryCaptureCookies(url)
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                if (request?.isForMainFrame == true) {
                                    isPageLoading = false
                                    loadError = if (request.url.toString() == failedSslUrl ||
                                        error?.errorCode == ERROR_FAILED_SSL_HANDSHAKE
                                    ) sslError else "Не удалось загрузить страницу входа. Проверьте интернет или повторите позже."
                                }
                            }

                            override fun onReceivedSslError(
                                view: WebView?,
                                handler: SslErrorHandler?,
                                error: SslError?,
                            ) {
                                handler?.cancel()
                                // Только onReceivedError сообщает, какой фрейм не загрузился.
                                failedSslUrl = error?.url
                            }

                            override fun onRenderProcessGone(
                                view: WebView?,
                                detail: RenderProcessGoneDetail?,
                            ): Boolean {
                                isPageLoading = false
                                rendererGone = true
                                loadError = rendererError
                                return true
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val scheme = request?.url?.scheme?.lowercase() ?: return false
                                return scheme != "http" && scheme != "https"
                            }
                        }
                        loadUrl(authConfig.loginUrl)
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StudentPickerContent(
    students: List<Student>,
    isLoading: Boolean,
    errorMessage: String?,
    onSelectStudent: (Student) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.auth_choose_student)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.auth_choose_student_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )

            if (errorMessage != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.auth_loading_students),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    items(students, key = { it.id }) { student ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onSelectStudent(student) },
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = student.shortName,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    )
                                    Text(
                                        text = "${student.className} · ${student.schoolName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
