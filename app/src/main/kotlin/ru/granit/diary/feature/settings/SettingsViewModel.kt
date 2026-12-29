package ru.granit.diary.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.entity.Student
import ru.granit.diary.core.storage.prefs.GradeColorScheme
import ru.granit.diary.core.storage.prefs.ThemeMode
import ru.granit.diary.core.storage.prefs.UserPreferences
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.sync.SyncScheduler

data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val activeStudent: Student? = null,
    val isDemoMode: Boolean = false,
    val sessionExpired: Boolean = false,
    val cacheClearedSignal: Boolean = false,
    val loggedOutSignal: Boolean = false,
)

class SettingsViewModel(
    private val appContext: Context,
    private val repository: DiaryRepository,
    private val preferencesStore: UserPreferencesStore,
) : ViewModel() {

    private val _cacheCleared = MutableStateFlow(false)
    private val _loggedOut = MutableStateFlow(false)

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesStore.preferencesFlow,
        repository.sessionFlow,
        repository.observeStudents(),
        repository.observeSyncStatus(),
        combine(_cacheCleared, _loggedOut) { a, b -> a to b },
    ) { prefs, session, students, syncStatus, (cleared, loggedOut) ->
        val activeStudent = students.firstOrNull { it.id == session?.selectedStudentId }
            ?: students.firstOrNull()
        SettingsUiState(
            preferences = prefs,
            activeStudent = activeStudent,
            isDemoMode = session?.isDemoMode == true,
            sessionExpired = syncStatus.lastError is DiaryError.SessionExpired,
            cacheClearedSignal = cleared,
            loggedOutSignal = loggedOut,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesStore.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setDynamicColorEnabled(enabled) }
    }

    fun setGradeColorScheme(scheme: GradeColorScheme) {
        viewModelScope.launch { preferencesStore.setGradeColorScheme(scheme) }
    }

    fun setRoundingThreshold(threshold: Double) {
        viewModelScope.launch { preferencesStore.setRoundingThreshold(threshold) }
    }

    fun setWeekLength(days: Int) {
        viewModelScope.launch {
            preferencesStore.setShowSunday(days == 7)
            preferencesStore.setWeekDays(if (days >= 6) 6 else 5)
        }
    }

    fun setAutoSwitchMinutes(minutes: Int) {
        viewModelScope.launch { preferencesStore.setAutoSwitchTomorrowMinutes(minutes) }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setNotificationsEnabled(enabled)
            val interval = preferencesStore.getPreferences().syncIntervalMinutes
            SyncScheduler.schedule(appContext, enabled = enabled, intervalMinutes = interval)
        }
    }

    fun setSyncIntervalMinutes(minutes: Int) {
        viewModelScope.launch {
            preferencesStore.setSyncIntervalMinutes(minutes)
            val enabled = preferencesStore.getPreferences().notificationsEnabled
            SyncScheduler.schedule(appContext, enabled = enabled, intervalMinutes = minutes)
        }
    }

    fun setQuietHoursEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setQuietHoursEnabled(enabled) }
    }

    fun copyDiagnosticReport() {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId
            val report = repository.buildDiagnosticReport(studentId)
            val clipboard = appContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Гранит — диагностика", report))
            android.widget.Toast.makeText(
                appContext,
                "Диагностический отчёт скопирован",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            repository.clearCacheOnly()
            _cacheCleared.value = true
        }
    }

    fun consumeCacheCleared() {
        _cacheCleared.value = false
    }

    fun logout() {
        viewModelScope.launch {
            repository.clearSessionAndCache()
            _loggedOut.value = true
        }
    }

    fun consumeLogout() {
        _loggedOut.value = false
    }
}
