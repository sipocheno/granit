package ru.granit.diary.core.storage.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode(val label: String) {
    SYSTEM("Системная"),
    LIGHT("Светлая"),
    DARK("Тёмная"),
}

enum class GradeColorScheme(val label: String) {
    CLASSIC("Классическая"),
    SOFT("Пастельная"),
    CONTRAST("Контрастная"),
}

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColorEnabled: Boolean = true,
    val gradeColorScheme: GradeColorScheme = GradeColorScheme.CLASSIC,
    val roundingThreshold: Double = 4.50,
    val weekDays: Int = 5,
    val showSunday: Boolean = false,
    val autoSwitchTomorrowMinutes: Int = 17 * 60, // 17:00
    val notificationsEnabled: Boolean = true,
    val syncIntervalMinutes: Int = 60,
    val quietHoursEnabled: Boolean = true,
    val quietHoursStartMinutes: Int = 22 * 60, // 22:00
    val quietHoursEndMinutes: Int = 7 * 60 + 30, // 07:30
)

private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "granit_user_prefs",
)

/**
 * Хранилище пользовательских настроек на базе Preferences DataStore.
 */
class UserPreferencesStore(private val context: Context) {

    private val dataStore get() = context.applicationContext.userPreferencesDataStore

    val preferencesFlow: Flow<UserPreferences> = dataStore.data.map { prefs ->
        UserPreferences(
            themeMode = prefs[KEY_THEME_MODE]
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            dynamicColorEnabled = prefs[KEY_DYNAMIC_COLOR] ?: true,
            gradeColorScheme = prefs[KEY_GRADE_COLOR_SCHEME]
                ?.let { runCatching { GradeColorScheme.valueOf(it) }.getOrNull() }
                ?: GradeColorScheme.CLASSIC,
            roundingThreshold = (prefs[KEY_ROUNDING_THRESHOLD] ?: 4.50).coerceIn(4.50, 4.85),
            weekDays = if (prefs[KEY_WEEK_DAYS] == 6) 6 else 5,
            showSunday = prefs[KEY_SHOW_SUNDAY] ?: false,
            autoSwitchTomorrowMinutes = (prefs[KEY_AUTO_SWITCH_MINUTES] ?: (17 * 60)).coerceIn(0, 1439),
            notificationsEnabled = prefs[KEY_NOTIFICATIONS_ENABLED] ?: true,
            syncIntervalMinutes = (prefs[KEY_SYNC_INTERVAL_MINUTES] ?: 60).coerceIn(30, 180),
            quietHoursEnabled = prefs[KEY_QUIET_HOURS_ENABLED] ?: true,
            quietHoursStartMinutes = (prefs[KEY_QUIET_START_MINUTES] ?: (22 * 60)).coerceIn(0, 1439),
            quietHoursEndMinutes = (prefs[KEY_QUIET_END_MINUTES] ?: (7 * 60 + 30)).coerceIn(0, 1439),
        )
    }

    suspend fun getPreferences(): UserPreferences = preferencesFlow.first()

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setGradeColorScheme(scheme: GradeColorScheme) {
        dataStore.edit { it[KEY_GRADE_COLOR_SCHEME] = scheme.name }
    }

    suspend fun setRoundingThreshold(threshold: Double) {
        dataStore.edit { it[KEY_ROUNDING_THRESHOLD] = threshold.coerceIn(4.50, 4.85) }
    }

    suspend fun setWeekDays(days: Int) {
        dataStore.edit { it[KEY_WEEK_DAYS] = if (days == 6) 6 else 5 }
    }

    suspend fun setShowSunday(show: Boolean) {
        dataStore.edit { it[KEY_SHOW_SUNDAY] = show }
    }

    suspend fun setAutoSwitchTomorrowMinutes(minutes: Int) {
        dataStore.edit { it[KEY_AUTO_SWITCH_MINUTES] = minutes.coerceIn(0, 1439) }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setSyncIntervalMinutes(minutes: Int) {
        dataStore.edit { it[KEY_SYNC_INTERVAL_MINUTES] = minutes.coerceIn(30, 180) }
    }

    suspend fun setQuietHoursEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_QUIET_HOURS_ENABLED] = enabled }
    }

    suspend fun setQuietHours(startMinutes: Int, endMinutes: Int) {
        dataStore.edit {
            it[KEY_QUIET_START_MINUTES] = startMinutes.coerceIn(0, 1439)
            it[KEY_QUIET_END_MINUTES] = endMinutes.coerceIn(0, 1439)
        }
    }

    private companion object {
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val KEY_GRADE_COLOR_SCHEME = stringPreferencesKey("grade_color_scheme")
        val KEY_ROUNDING_THRESHOLD = doublePreferencesKey("rounding_threshold")
        val KEY_WEEK_DAYS = intPreferencesKey("week_days")
        val KEY_SHOW_SUNDAY = booleanPreferencesKey("show_sunday")
        val KEY_AUTO_SWITCH_MINUTES = intPreferencesKey("auto_switch_tomorrow_minutes")
        val KEY_NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val KEY_SYNC_INTERVAL_MINUTES = intPreferencesKey("sync_interval_minutes")
        val KEY_QUIET_HOURS_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
        val KEY_QUIET_START_MINUTES = intPreferencesKey("quiet_hours_start_minutes")
        val KEY_QUIET_END_MINUTES = intPreferencesKey("quiet_hours_end_minutes")
    }
}
