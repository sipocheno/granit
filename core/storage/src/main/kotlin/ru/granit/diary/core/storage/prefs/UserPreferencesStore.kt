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
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.granit.diary.core.model.calculator.WorkTypeWeights
import ru.granit.diary.core.model.entity.BellPresets
import ru.granit.diary.core.model.entity.BellSlot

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
    val notifyNewGrades: Boolean = true,
    val notifyGradeMaxValue: Int? = null, // null = все оценки; 4/3/2 = только <= порога
    val notifyNewHomework: Boolean = true,
    val notifyScheduleChanges: Boolean = true,
    val notifyRemarks: Boolean = true,
    val eveningDigestEnabled: Boolean = false,
    val eveningDigestMinutes: Int = 19 * 60, // 19:00
    val liveLessonTimerEnabled: Boolean = false,
    val syncIntervalMinutes: Int = 60,
    val quietHoursEnabled: Boolean = true,
    val quietHoursStartMinutes: Int = 22 * 60, // 22:00
    val quietHoursEndMinutes: Int = 7 * 60 + 30, // 07:30
    val workTypeWeights: Map<String, Double> = emptyMap(),
    val subjectTargets: Map<String, Int> = emptyMap(),
    val advancedModeEnabled: Boolean = false,
    val customBellsEnabled: Boolean = false,
    val customBells: List<BellSlot> = BellPresets.STANDARD,
    val customBellDurationMinutes: Int = 45,
    val customBreakDurationMinutes: Int = 10,
    val widgetShowOnlyUndoneHomework: Boolean = false,
)

private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "granit_user_prefs",
)

private val prefsJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/**
 * Хранилище пользовательских настроек на базе Preferences DataStore.
 */
class UserPreferencesStore(private val context: Context) {

    private val dataStore get() = context.applicationContext.userPreferencesDataStore

    val preferencesFlow: Flow<UserPreferences> = dataStore.data.map { prefs ->
        val workTypeWeights = prefs[KEY_WORK_TYPE_WEIGHTS]
            ?.let { raw ->
                try {
                    prefsJson.decodeFromString<Map<String, Double>>(raw)
                } catch (e: Exception) {
                    android.util.Log.w("GranitPrefs", "workTypeWeights parse failed: ${e.javaClass.simpleName}")
                    null
                }
            }
            .orEmpty()
        val subjectTargets = prefs[KEY_SUBJECT_TARGETS]
            ?.let { raw ->
                try {
                    prefsJson.decodeFromString<Map<String, Int>>(raw)
                } catch (e: Exception) {
                    android.util.Log.w("GranitPrefs", "subjectTargets parse failed: ${e.javaClass.simpleName}")
                    null
                }
            }
            .orEmpty()
        val customBells = prefs[KEY_CUSTOM_BELLS]
            ?.let { raw ->
                try {
                    prefsJson.decodeFromString<List<BellSlot>>(raw)
                } catch (e: Exception) {
                    android.util.Log.w("GranitPrefs", "customBells parse failed: ${e.javaClass.simpleName}")
                    null
                }
            }
            ?.takeIf { it.isNotEmpty() }
            ?: BellPresets.STANDARD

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
            notifyNewGrades = prefs[KEY_NOTIFY_NEW_GRADES] ?: true,
            notifyGradeMaxValue = prefs[KEY_NOTIFY_GRADE_MAX_VALUE]?.takeIf { it in 2..5 },
            notifyNewHomework = prefs[KEY_NOTIFY_NEW_HOMEWORK] ?: true,
            notifyScheduleChanges = prefs[KEY_NOTIFY_SCHEDULE_CHANGES] ?: true,
            notifyRemarks = prefs[KEY_NOTIFY_REMARKS] ?: true,
            eveningDigestEnabled = prefs[KEY_EVENING_DIGEST_ENABLED] ?: false,
            eveningDigestMinutes = (prefs[KEY_EVENING_DIGEST_MINUTES] ?: (19 * 60)).coerceIn(18 * 60, 21 * 60),
            liveLessonTimerEnabled = prefs[KEY_LIVE_LESSON_TIMER_ENABLED] ?: false,
            syncIntervalMinutes = (prefs[KEY_SYNC_INTERVAL_MINUTES] ?: 60).coerceIn(30, 180),
            quietHoursEnabled = prefs[KEY_QUIET_HOURS_ENABLED] ?: true,
            quietHoursStartMinutes = (prefs[KEY_QUIET_START_MINUTES] ?: (22 * 60)).coerceIn(0, 1439),
            quietHoursEndMinutes = (prefs[KEY_QUIET_END_MINUTES] ?: (7 * 60 + 30)).coerceIn(0, 1439),
            workTypeWeights = workTypeWeights,
            subjectTargets = subjectTargets,
            advancedModeEnabled = prefs[KEY_ADVANCED_MODE] ?: false,
            customBellsEnabled = prefs[KEY_CUSTOM_BELLS_ENABLED] ?: false,
            customBells = customBells,
            customBellDurationMinutes = (prefs[KEY_CUSTOM_BELL_DURATION] ?: 45).coerceIn(25, 60),
            customBreakDurationMinutes = (prefs[KEY_CUSTOM_BREAK_DURATION] ?: 10).coerceIn(5, 30),
            widgetShowOnlyUndoneHomework = prefs[KEY_WIDGET_SHOW_ONLY_UNDONE_HW] ?: false,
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

    suspend fun setNotifyNewGrades(enabled: Boolean) {
        dataStore.edit { it[KEY_NOTIFY_NEW_GRADES] = enabled }
    }

    suspend fun setNotifyGradeMaxValue(maxValue: Int?) {
        dataStore.edit {
            if (maxValue == null || maxValue !in 2..5) {
                it.remove(KEY_NOTIFY_GRADE_MAX_VALUE)
            } else {
                it[KEY_NOTIFY_GRADE_MAX_VALUE] = maxValue
            }
        }
    }

    suspend fun setSubjectTarget(subjectId: String, targetGrade: Int?) {
        if (subjectId.isBlank()) return
        dataStore.edit { prefs ->
            val current = prefs[KEY_SUBJECT_TARGETS]
                ?.let { runCatching { prefsJson.decodeFromString<Map<String, Int>>(it) }.getOrNull() }
                ?.toMutableMap()
                ?: mutableMapOf()
            if (targetGrade == null || targetGrade !in 3..5) {
                current.remove(subjectId)
            } else {
                current[subjectId] = targetGrade
            }
            prefs[KEY_SUBJECT_TARGETS] = prefsJson.encodeToString(current)
        }
    }

    suspend fun setCustomBellDurations(lessonMinutes: Int, breakMinutes: Int) {
        dataStore.edit {
            it[KEY_CUSTOM_BELL_DURATION] = lessonMinutes.coerceIn(25, 60)
            it[KEY_CUSTOM_BREAK_DURATION] = breakMinutes.coerceIn(5, 30)
        }
    }

    suspend fun setWidgetShowOnlyUndoneHomework(onlyUndone: Boolean) {
        dataStore.edit { it[KEY_WIDGET_SHOW_ONLY_UNDONE_HW] = onlyUndone }
    }

    suspend fun setNotifyNewHomework(enabled: Boolean) {
        dataStore.edit { it[KEY_NOTIFY_NEW_HOMEWORK] = enabled }
    }

    suspend fun setNotifyScheduleChanges(enabled: Boolean) {
        dataStore.edit { it[KEY_NOTIFY_SCHEDULE_CHANGES] = enabled }
    }

    suspend fun setNotifyRemarks(enabled: Boolean) {
        dataStore.edit { it[KEY_NOTIFY_REMARKS] = enabled }
    }

    suspend fun setEveningDigest(enabled: Boolean, minutes: Int? = null) {
        dataStore.edit {
            it[KEY_EVENING_DIGEST_ENABLED] = enabled
            if (minutes != null) {
                it[KEY_EVENING_DIGEST_MINUTES] = minutes.coerceIn(18 * 60, 21 * 60)
            }
        }
    }

    suspend fun setLiveLessonTimerEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_LIVE_LESSON_TIMER_ENABLED] = enabled }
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

    suspend fun setWorkTypeWeight(workType: String, weight: Double?) {
        val key = WorkTypeWeights.normalize(workType)
        if (key.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[KEY_WORK_TYPE_WEIGHTS]
                ?.let { runCatching { prefsJson.decodeFromString<Map<String, Double>>(it) }.getOrNull() }
                ?.toMutableMap()
                ?: mutableMapOf()
            if (weight == null || weight <= 0.0) {
                current.remove(key)
            } else {
                current[key] = weight.coerceIn(0.5, 5.0)
            }
            prefs[KEY_WORK_TYPE_WEIGHTS] = prefsJson.encodeToString(current)
        }
    }

    suspend fun resetWorkTypeWeights() {
        dataStore.edit { it.remove(KEY_WORK_TYPE_WEIGHTS) }
    }

    suspend fun setAdvancedModeEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_ADVANCED_MODE] = enabled }
    }

    suspend fun setCustomBellsEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_CUSTOM_BELLS_ENABLED] = enabled }
    }

    suspend fun setCustomBells(slots: List<BellSlot>) {
        if (slots.isEmpty()) return
        val normalized = slots
            .sortedBy { it.number }
            .map { it.copy(startMinutes = it.startMinutes.coerceIn(0, 1438), endMinutes = it.endMinutes.coerceIn(1, 1439)) }
        dataStore.edit { it[KEY_CUSTOM_BELLS] = prefsJson.encodeToString(normalized) }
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
        val KEY_NOTIFY_NEW_GRADES = booleanPreferencesKey("notify_new_grades")
        val KEY_NOTIFY_GRADE_MAX_VALUE = intPreferencesKey("notify_grade_max_value")
        val KEY_NOTIFY_NEW_HOMEWORK = booleanPreferencesKey("notify_new_homework")
        val KEY_NOTIFY_SCHEDULE_CHANGES = booleanPreferencesKey("notify_schedule_changes")
        val KEY_NOTIFY_REMARKS = booleanPreferencesKey("notify_remarks")
        val KEY_EVENING_DIGEST_ENABLED = booleanPreferencesKey("evening_digest_enabled")
        val KEY_EVENING_DIGEST_MINUTES = intPreferencesKey("evening_digest_minutes")
        val KEY_LIVE_LESSON_TIMER_ENABLED = booleanPreferencesKey("live_lesson_timer_enabled")
        val KEY_SYNC_INTERVAL_MINUTES = intPreferencesKey("sync_interval_minutes")
        val KEY_QUIET_HOURS_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
        val KEY_QUIET_START_MINUTES = intPreferencesKey("quiet_hours_start_minutes")
        val KEY_QUIET_END_MINUTES = intPreferencesKey("quiet_hours_end_minutes")
        val KEY_WORK_TYPE_WEIGHTS = stringPreferencesKey("work_type_weights")
        val KEY_SUBJECT_TARGETS = stringPreferencesKey("subject_targets_json")
        val KEY_ADVANCED_MODE = booleanPreferencesKey("advanced_mode_enabled")
        val KEY_CUSTOM_BELLS_ENABLED = booleanPreferencesKey("custom_bells_enabled")
        val KEY_CUSTOM_BELLS = stringPreferencesKey("custom_bells_json")
        val KEY_CUSTOM_BELL_DURATION = intPreferencesKey("custom_bell_duration_min")
        val KEY_CUSTOM_BREAK_DURATION = intPreferencesKey("custom_break_duration_min")
        val KEY_WIDGET_SHOW_ONLY_UNDONE_HW = booleanPreferencesKey("widget_show_only_undone_hw")
    }
}
