package ru.granit.diary.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.contract.DiaryResult
import ru.granit.diary.core.model.contract.SessionCredentials
import ru.granit.diary.core.model.entity.Student
import ru.granit.diary.data.DiaryRepository

enum class AuthStep {
    WELCOME,
    WEB_LOGIN,
    STUDENT_PICKER,
}

data class AuthUiState(
    val step: AuthStep = AuthStep.WELCOME,
    val isLoading: Boolean = false,
    val students: List<Student> = emptyList(),
    val errorMessage: String? = null,
    val isCompleted: Boolean = false,
)

class AuthViewModel(
    private val repository: DiaryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun openEsiaLogin() {
        _uiState.update { it.copy(step = AuthStep.WEB_LOGIN, errorMessage = null) }
    }

    fun backToWelcome() {
        _uiState.update { it.copy(step = AuthStep.WELCOME, errorMessage = null, isLoading = false) }
    }

    fun openStudentPickerFromExisting() {
        viewModelScope.launch {
            _uiState.update { it.copy(step = AuthStep.STUDENT_PICKER, isLoading = true, errorMessage = null) }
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
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            repository.clearCacheOnly()
            repository.saveSession(
                SessionCredentials(
                    isDemoMode = true,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                ),
            )
            when (val result = repository.syncStudents()) {
                is DiaryResult.Success -> {
                    val students = result.data
                    if (students.size == 1) {
                        selectStudent(students.first())
                    } else {
                        _uiState.update {
                            it.copy(
                                step = AuthStep.STUDENT_PICKER,
                                students = students,
                                isLoading = false,
                            )
                        }
                    }
                }
                is DiaryResult.Failure -> _uiState.update {
                    it.copy(isLoading = false, errorMessage = errorText(result.error))
                }
            }
        }
    }

    fun onCookiesCaptured(cookies: Map<String, String>, userAgent: String) {
        if (_uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            repository.clearCacheOnly()
            repository.saveSession(
                SessionCredentials(
                    cookies = cookies,
                    userAgent = userAgent,
                    isDemoMode = false,
                    updatedAtEpochMillis = System.currentTimeMillis(),
                ),
            )
            when (val result = repository.syncStudents()) {
                is DiaryResult.Success -> {
                    val students = result.data
                    if (students.size == 1) {
                        selectStudent(students.first())
                    } else if (students.isNotEmpty()) {
                        _uiState.update {
                            it.copy(
                                step = AuthStep.STUDENT_PICKER,
                                students = students,
                                isLoading = false,
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                step = AuthStep.WELCOME,
                                errorMessage = "Не удалось найти привязанных учеников в профиле.",
                            )
                        }
                    }
                }
                is DiaryResult.Failure -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        step = AuthStep.WELCOME,
                        errorMessage = errorText(result.error),
                    )
                }
            }
        }
    }

    fun selectStudent(student: Student) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            repository.selectStudent(student.id)
            repository.bootstrapStudent(student.id)
            _uiState.update { it.copy(isLoading = false, isCompleted = true) }
        }
    }

    fun consumeCompletion() {
        _uiState.update { it.copy(isCompleted = false) }
    }

    private fun errorText(error: DiaryError): String = when (error) {
        DiaryError.SessionExpired -> "Сессия не подтвердилась. Попробуйте войти ещё раз."
        DiaryError.NetworkUnavailable -> "Нет подключения к интернету."
        DiaryError.PortalMaintenance -> "Портал дневника временно недоступен."
        is DiaryError.ParseError -> "Не удалось разобрать ответ портала."
        is DiaryError.Unknown -> error.message ?: "Произошла неизвестная ошибка."
    }
}
