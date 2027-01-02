package ru.granit.diary.feature.auth

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.contract.DiaryResult
import ru.granit.diary.core.model.contract.PortalAuthConfig
import ru.granit.diary.core.model.contract.PortalDescriptor
import ru.granit.diary.core.model.contract.PortalIds
import ru.granit.diary.core.model.contract.PortalRegistry
import ru.granit.diary.core.model.contract.SessionCredentials
import ru.granit.diary.core.model.contract.SessionStorage
import ru.granit.diary.core.model.entity.Student
import ru.granit.diary.core.storage.security.EncryptedSessionStore
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.data.SessionBackupCrypto

enum class AuthStep {
    WELCOME,
    WEB_LOGIN,
    STUDENT_PICKER,
}

data class AuthUiState(
    val step: AuthStep = AuthStep.WELCOME,
    val availablePortals: List<PortalDescriptor> = emptyList(),
    val selectedPortalId: String = PortalIds.SPB,
    val activeAuthConfig: PortalAuthConfig? = null,
    val isLoading: Boolean = false,
    val students: List<Student> = emptyList(),
    val errorMessage: String? = null,
    val isCompleted: Boolean = false,
)

class AuthViewModel(
    private val appContext: Context,
    private val repository: DiaryRepository,
    private val portalRegistry: PortalRegistry,
    sessionStorage: SessionStorage,
) : ViewModel() {

    private var authEpoch = 0L

    private val _uiState = MutableStateFlow(
        AuthUiState(
            availablePortals = portalRegistry.interactive().map { it.descriptor },
            selectedPortalId = portalRegistry.defaultPortalId,
            activeAuthConfig = portalRegistry.getOrDefault(portalRegistry.defaultPortalId).authConfig,
            errorMessage = if ((sessionStorage as? EncryptedSessionStore)?.consumeKeyInvalidatedFlag() == true) {
                "Ключ шифрования системы был сброшен (например, после смены блокировки экрана). Войдите заново или восстановите сессию из файла."
            } else {
                null
            },
        ),
    )
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun selectPortal(portalId: String) {
        val provider = portalRegistry.get(portalId) ?: return
        _uiState.update {
            it.copy(
                selectedPortalId = provider.descriptor.id,
                activeAuthConfig = provider.authConfig,
                errorMessage = null,
            )
        }
    }

    fun openEsiaLogin(portalId: String = _uiState.value.selectedPortalId) {
        val provider = portalRegistry.getOrDefault(portalId)
        _uiState.update {
            it.copy(
                step = AuthStep.WEB_LOGIN,
                selectedPortalId = provider.descriptor.id,
                activeAuthConfig = provider.authConfig,
                isLoading = false,
                errorMessage = null,
            )
        }
    }

    fun backToWelcome() {
        authEpoch++
        _uiState.update { it.copy(step = AuthStep.WELCOME, errorMessage = null, isLoading = false) }
    }

    fun openStudentPickerFromExisting() {
        viewModelScope.launch {
            _uiState.update { it.copy(step = AuthStep.STUDENT_PICKER, isLoading = true, errorMessage = null) }
            val cached = repository.observeStudents().first()
            _uiState.update { it.copy(students = cached, isLoading = cached.isEmpty()) }
            when (val result = repository.syncStudents()) {
                is DiaryResult.Success -> _uiState.update {
                    it.copy(students = result.data, isLoading = false)
                }
                is DiaryResult.Failure -> _uiState.update {
                    it.copy(isLoading = false, errorMessage = errorText(result.error))
                }
            }
        }
    }

    fun enterDemoMode() {
        if (!ru.granit.diary.di.DemoSourceProvider.isAvailable) return
        authenticate(SessionCredentials(providerId = PortalIds.DEMO))
    }

    fun onCookiesCaptured(cookies: Map<String, String>, userAgent: String, retryLogin: () -> Boolean) {
        authenticate(
            SessionCredentials(
                providerId = _uiState.value.selectedPortalId,
                cookies = cookies,
                userAgent = userAgent,
                updatedAtEpochMillis = System.currentTimeMillis(),
            ),
            retryLogin,
        )
    }

    private fun authenticate(
        session: SessionCredentials,
        retryLogin: (() -> Boolean)? = null,
        bypassLoadingCheck: Boolean = false,
    ) {
        if (!bypassLoadingCheck && _uiState.value.isLoading) return
        val epoch = ++authEpoch
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val result = repository.authenticate(session)) {
                is DiaryResult.Success -> {
                    if (epoch != authEpoch) return@launch
                    val student = result.data.singleOrNull()
                        ?: result.data.firstOrNull { it.id == session.selectedStudentId }
                    if (student != null) {
                        selectStudent(student)
                    } else {
                        _uiState.update { it.copy(step = AuthStep.STUDENT_PICKER, students = result.data, isLoading = false) }
                    }
                }
                is DiaryResult.Failure -> {
                    if (epoch != authEpoch) return@launch
                    if (result.error == DiaryError.SessionExpired && retryLogin != null &&
                        _uiState.value.step == AuthStep.WEB_LOGIN
                    ) {
                        _uiState.update { it.copy(isLoading = false) }
                        if (retryLogin()) return@launch
                    }
                    _uiState.update {
                        it.copy(isLoading = false, step = AuthStep.WELCOME, errorMessage = errorText(result.error))
                    }
                }
            }
        }
    }

    fun selectStudent(student: Student) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            repository.selectStudent(student.id)
            repository.bootstrapStudent(student.id)
            ru.granit.diary.widget.WidgetUpdater.refreshAll(appContext)
            _uiState.update { it.copy(isLoading = false, isCompleted = true) }
        }
    }

    fun restoreSessionFromUri(uri: Uri, password: String, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val raw = withContext(Dispatchers.IO) {
                try {
                    ru.granit.diary.data.FileSaveHelper.readText(appContext, uri, 1024 * 1024)
                } catch (_: Exception) {
                    null
                }
            }
            if (raw.isNullOrBlank()) {
                _uiState.update { it.copy(isLoading = false, errorMessage = "Не удалось прочитать файл сессии.") }
                onResult(false)
                return@launch
            }
            val decrypted = withContext(Dispatchers.Default) { SessionBackupCrypto.decrypt(raw, password) }
            decrypted.fold(
                onSuccess = { creds ->
                    if (creds.isDemoMode) {
                        _uiState.update { it.copy(isLoading = false, errorMessage = "Демосессию нельзя восстановить из файла") }
                        onResult(false)
                    } else {
                        onResult(true)
                        authenticate(creds, bypassLoadingCheck = true)
                    }
                },
                onFailure = {
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = "Неверный пароль или повреждённый файл сессии.")
                    }
                    onResult(false)
                },
            )
        }
    }

    fun consumeCompletion() {
        _uiState.update { it.copy(isCompleted = false) }
    }

    private fun errorText(error: DiaryError): String = when (error) {
        DiaryError.SessionExpired -> appContext.getString(ru.granit.diary.R.string.auth_session_unconfirmed)
        DiaryError.NetworkUnavailable -> "Нет подключения к интернету."
        DiaryError.PortalMaintenance -> "Портал дневника временно недоступен."
        is DiaryError.ParseError -> "Не удалось разобрать ответ портала."
        is DiaryError.Unknown -> error.message ?: "Произошла неизвестная ошибка."
    }
}
