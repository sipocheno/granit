package ru.granit.diary.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.granit.diary.BuildConfig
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
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs by lazy { appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private var downloadJob: Job? = null

    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    fun checkSilentlyIfDue(isDemoMode: Boolean) {
        if (isDemoMode || _state.value.isChecking || _state.value.availableUpdate != null) return
        scope.launch {
            val userPrefs = preferencesStore.getPreferences()
            val elapsed = System.currentTimeMillis() - userPrefs.lastUpdateCheckEpochMillis
            if (!userPrefs.autoCheckUpdatesEnabled || elapsed < UpdateChecker.AUTO_CHECK_INTERVAL_MS) {
                return@launch
            }
            performCheck(manual = false)
        }
    }

    fun checkNow() {
        if (_state.value.isChecking) return
        scope.launch { performCheck(manual = true) }
    }

    private suspend fun performCheck(manual: Boolean) {
        _state.update { it.copy(isChecking = true, statusMessage = null) }
        val result = UpdateChecker.checkLatest(BuildConfig.VERSION_NAME)
        preferencesStore.setLastUpdateCheckEpochMillis(System.currentTimeMillis())
        val skipped = prefs.getString(KEY_SKIPPED_VERSION, null)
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
            _state.update { it.copy(downloadProgress = 0, statusMessage = null, bannerDismissed = false) }
            try {
                val res = UpdateChecker.downloadApk(appContext, update) { pct ->
                    _state.update { it.copy(downloadProgress = pct) }
                }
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
                        } else if (!downloaded.sha256Verified) {
                            _state.update {
                                it.copy(statusMessage = "Внимание: контрольная сумма SHA-256 отсутствует в релизе")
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
            } catch (_: CancellationException) {
                _state.update { it.copy(downloadProgress = null, statusMessage = "Загрузка отменена") }
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
    }

    fun dismissBanner() {
        _state.update { it.copy(bannerDismissed = true) }
    }

    fun skipCurrentVersion() {
        val version = _state.value.availableUpdate?.versionName ?: return
        prefs.edit { putString(KEY_SKIPPED_VERSION, version) }
        _state.update { it.copy(availableUpdate = null, bannerDismissed = true) }
    }

    fun consumeStatusMessage() {
        _state.update { it.copy(statusMessage = null) }
    }

    companion object {
        private const val PREFS_NAME = "granit_updates_prefs"
        private const val KEY_SKIPPED_VERSION = "skipped_version"
    }
}
