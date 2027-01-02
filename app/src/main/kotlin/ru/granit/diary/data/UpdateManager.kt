package ru.granit.diary.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.granit.diary.BuildConfig
import ru.granit.diary.core.storage.prefs.AppStateStore
import ru.granit.diary.core.storage.prefs.UserPreferencesStore

data class UpdateState(
    val isChecking: Boolean = false,
    val availableUpdate: AppUpdateInfo? = null,
    val downloadProgress: Int? = null,
    val bannerDismissed: Boolean = false,
    val statusMessage: String? = null,
) {
    val showBanner: Boolean
        get() = availableUpdate != null && !bannerDismissed
}

/**
 * Единый менеджер обновлений приложения (используется и в «Дневнике», и в «Настройках»).
 */
class UpdateManager(
    private val appContext: Context,
    private val preferencesStore: UserPreferencesStore,
    private val appStateStore: AppStateStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var checkJob: Job? = null
    private val checkMutex = Mutex()
    private var downloadJob: Job? = null
    private val downloadMutex = Mutex()

    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    fun checkSilentlyIfDue(isDemoMode: Boolean) {
        if (isDemoMode || _state.value.availableUpdate != null || checkJob?.isActive == true) return
        checkJob = scope.launch {
            if (!checkMutex.tryLock()) return@launch
            try {
                val userPrefs = preferencesStore.getPreferences()
                val elapsed = System.currentTimeMillis() - userPrefs.lastUpdateCheckEpochMillis
                if (!userPrefs.autoCheckUpdatesEnabled || elapsed in 0 until UpdateChecker.AUTO_CHECK_INTERVAL_MS) {
                    return@launch
                }
                performCheck(manual = false)
            } finally {
                checkMutex.unlock()
            }
        }
    }

    fun checkNow() {
        if (checkJob?.isActive == true) return
        checkJob = scope.launch {
            if (!checkMutex.tryLock()) return@launch
            try {
                performCheck(manual = true)
            } finally {
                checkMutex.unlock()
            }
        }
    }

    private suspend fun performCheck(manual: Boolean) {
        _state.update { it.copy(isChecking = true, statusMessage = null) }
        val result = try {
            UpdateChecker.checkLatest(BuildConfig.VERSION_NAME)
        } catch (e: CancellationException) {
            _state.update { it.copy(isChecking = false) }
            throw e
        }
        preferencesStore.setLastUpdateCheckEpochMillis(System.currentTimeMillis())
        val skipped = appStateStore.getSkippedUpdateVersion()
        result.fold(
            onSuccess = { info ->
                val effective = if (!manual && info != null && info.versionName == skipped) null else info
                _state.update {
                    it.copy(
                        isChecking = false,
                        availableUpdate = effective ?: if (manual) null else it.availableUpdate,
                        bannerDismissed = if (manual) false else it.bannerDismissed,
                        statusMessage = if (manual && info == null) {
                            "Установлена последняя версия (${BuildConfig.VERSION_NAME})"
                        } else {
                            null
                        },
                    )
                }
            },
            onFailure = {
                _state.update {
                    it.copy(
                        isChecking = false,
                        statusMessage = if (manual) "Не удалось проверить обновления" else null,
                    )
                }
            },
        )
    }

    fun downloadAndInstall() {
        val update = _state.value.availableUpdate ?: return
        if (downloadJob?.isActive == true) return
        downloadJob = scope.launch {
            downloadMutex.withLock { installUpdate(update) }
        }
    }

    private suspend fun CoroutineScope.installUpdate(update: AppUpdateInfo) {
        _state.update { it.copy(downloadProgress = 0, statusMessage = null, bannerDismissed = false) }
        try {
            val res = UpdateChecker.downloadApk(appContext, update) { pct ->
                if (isActive) _state.update { it.copy(downloadProgress = pct) }
            }
            ensureActive()
            _state.update { it.copy(downloadProgress = null) }
            res.fold(
                onSuccess = { downloaded ->
                    val launched = try {
                        UpdateChecker.launchInstaller(appContext, downloaded.uri)
                    } catch (_: Exception) {
                        false
                    }
                    if (!launched) {
                        _state.update {
                            it.copy(statusMessage = "Разрешите установку из этого источника и повторите")
                        }
                    }
                },
                onFailure = { err ->
                    val msg = if (err.message?.contains("SHA-256") == true) {
                        "Проверка контрольной суммы не пройдена — файл удалён"
                    } else {
                        "Не удалось скачать app-release.apk"
                    }
                    _state.update { it.copy(statusMessage = msg) }
                },
            )
        } catch (e: CancellationException) {
            _state.update { it.copy(downloadProgress = null, statusMessage = "Загрузка отменена") }
            throw e
        }
    }

    fun cancelDownload() {
        val job = downloadJob
        downloadJob = null
        job?.cancel()
    }

    fun dismissBanner() {
        _state.update { it.copy(bannerDismissed = true) }
    }

    fun skipCurrentVersion() {
        val version = _state.value.availableUpdate?.versionName ?: return
        cancelDownload()
        scope.launch { appStateStore.setSkippedUpdateVersion(version) }
        _state.update { it.copy(availableUpdate = null, downloadProgress = null, bannerDismissed = true) }
    }

    fun consumeStatusMessage() {
        _state.update { it.copy(statusMessage = null) }
    }
}
