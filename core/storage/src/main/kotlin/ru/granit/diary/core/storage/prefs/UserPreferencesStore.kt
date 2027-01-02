package ru.granit.diary.core.storage.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.granit.diary.core.model.contract.ParseDiagnostics
import ru.granit.diary.core.model.calculator.WorkTypeWeights
import ru.granit.diary.core.model.entity.BellPresets
import ru.granit.diary.core.model.entity.BellProfile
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

@Serializable
data class WidgetInstanceConfig(
    val opacityPercent: Int = 100,
    val fontScalePercent: Int = 100,
    val hideCompletedHomework: Boolean = false,
    val studentId: String? = null,
    val gradesWidgetMode: String = MODE_GRADES_RECENT,
    val homeworkShowDayToggle: Boolean = true,
) {
    companion object {
        const val MODE_GRADES_RECENT = "recent"
        const val MODE_GRADES_PROBLEMS = "problems"
        const val MODE_GRADES_AVERAGE = "average"
    }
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
    val morningBriefingEnabled: Boolean = false,
    val morningBriefingMinutesBefore: Int = 45,
    val prioritySubjects: Set<String> = emptySet(),
    val subjectGradeMaxOverrides: Map<String, Int> = emptyMap(),
    val subjectNotificationSounds: Map<String, String> = emptyMap(),
    val liveLessonTimerEnabled: Boolean = false,
    val lessonTimerAccentArgb: Int = 0xFF2563EB.toInt(),
    val syncIntervalMinutes: Int = 60,
    val quietHoursEnabled: Boolean = true,
    val quietDuringLessonsEnabled: Boolean = false,
    val quietHoursStartMinutes: Int = 22 * 60, // 22:00
    val quietHoursEndMinutes: Int = 7 * 60 + 30, // 07:30
    val workTypeWeights: Map<String, Double> = emptyMap(),
    val useDefaultTypeWeights: Boolean = true,
    val subjectTargets: Map<String, Int> = emptyMap(),
    val advancedModeEnabled: Boolean = false,
    val hiddenTabs: Set<String> = emptySet(),
    val launcherIconPreset: String = "classic",
    val customBellsEnabled: Boolean = false,
    val customBells: List<BellSlot> = BellPresets.STANDARD,
    val customBellDurationMinutes: Int = 45,
    val customBreakDurationMinutes: Int = 10,
    val bellProfiles: List<BellProfile> = BellProfile.builtIn(),
    val saturdayProfileId: String? = null,
    val widgetShowOnlyUndoneHomework: Boolean = false,
    val widgetConfigs: Map<String, WidgetInstanceConfig> = emptyMap(),
    val autoCheckUpdatesEnabled: Boolean = true,
    val lastUpdateCheckEpochMillis: Long = 0L,
    val colorblindShapesEnabled: Boolean = false,
    val onboardingCompleted: Boolean = false,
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
        val workTypeWeights = decodeMap<Double>(prefs[KEY_WORK_TYPE_WEIGHTS], "workTypeWeights")
        val subjectTargets = decodeMap<Int>(prefs[KEY_SUBJECT_TARGETS], "subjectTargets")
        val subjectGradeMaxOverrides = decodeMap<Int>(prefs[KEY_SUBJECT_GRADE_MAX], "subjectGradeMaxOverrides")
        val subjectNotificationSounds = decodeMap<String>(prefs[KEY_SUBJECT_SOUNDS], "subjectNotificationSounds")
        val prioritySubjects = prefs[KEY_PRIORITY_SUBJECTS]
            ?.let { raw ->
                runCatching { prefsJson.decodeFromString<Set<String>>(raw) }
                    .onFailure { ParseDiagnostics.report("UserPreferencesStore", "prioritySubjects", it) }
                    .getOrNull()
            }
            .orEmpty()
        val customBells = prefs[KEY_CUSTOM_BELLS]
            ?.let { raw ->
                runCatching { prefsJson.decodeFromString<List<BellSlot>>(raw) }
                    .onFailure { ParseDiagnostics.report("UserPreferencesStore", "customBells", it) }
                    .getOrNull()
            }
            ?.takeIf { it.isNotEmpty() }
            ?: BellPresets.STANDARD
        val bellProfiles = prefs[KEY_BELL_PROFILES]
            ?.let { raw ->
                runCatching { prefsJson.decodeFromString<List<BellProfile>>(raw) }
                    .onFailure { ParseDiagnostics.report("UserPreferencesStore", "bellProfiles", it) }
                    .getOrNull()
            }
            ?.takeIf { it.isNotEmpty() }
            ?.map { profile ->
                val normalized = profile.displayName()
                if (normalized != profile.name) profile.copy(name = normalized) else profile
            }
            ?: BellProfile.builtIn()
        val widgetConfigs = decodeMap<WidgetInstanceConfig>(prefs[KEY_WIDGET_CONFIGS], "widgetConfigs")

        UserPreferences(
            themeMode = prefs[KEY_THEME_MODE]
                ?.let {
                    runCatching { ThemeMode.valueOf(it) }
                        .onFailure { e -> ParseDiagnostics.report("UserPreferencesStore", "themeMode", e) }
                        .getOrNull()
                }
                ?: ThemeMode.SYSTEM,
            dynamicColorEnabled = prefs[KEY_DYNAMIC_COLOR] ?: true,
            gradeColorScheme = prefs[KEY_GRADE_COLOR_SCHEME]
                ?.let {
                    runCatching { GradeColorScheme.valueOf(it) }
                        .onFailure { e -> ParseDiagnostics.report("UserPreferencesStore", "gradeColorScheme", e) }
                        .getOrNull()
                }
                ?: GradeColorScheme.CLASSIC,
            roundingThreshold = sanitizeRoundingThreshold(prefs[KEY_ROUNDING_THRESHOLD]),
            weekDays = if (prefs[KEY_WEEK_DAYS] == 6) 6 else 5,
            showSunday = prefs[KEY_SHOW_SUNDAY] ?: false,
            autoSwitchTomorrowMinutes = (prefs[KEY_AUTO_SWITCH_MINUTES] ?: (17 * 60)).coerceIn(0, 1439),
            notificationsEnabled = prefs[KEY_NOTIFICATIONS_ENABLED] ?: true,
            notifyNewGrades = prefs[KEY_NOTIFY_NEW_GRADES] ?: true,
            notifyGradeMaxValue = prefs[KEY_NOTIFY_GRADE_MAX_VALUE]?.takeIf { it in 1..5 },
            notifyNewHomework = prefs[KEY_NOTIFY_NEW_HOMEWORK] ?: true,
            notifyScheduleChanges = prefs[KEY_NOTIFY_SCHEDULE_CHANGES] ?: true,
            notifyRemarks = prefs[KEY_NOTIFY_REMARKS] ?: true,
            eveningDigestEnabled = prefs[KEY_EVENING_DIGEST_ENABLED] ?: false,
            eveningDigestMinutes = (prefs[KEY_EVENING_DIGEST_MINUTES] ?: (19 * 60)).coerceIn(18 * 60, 21 * 60),
            morningBriefingEnabled = prefs[KEY_MORNING_BRIEFING_ENABLED] ?: false,
            morningBriefingMinutesBefore = (prefs[KEY_MORNING_BRIEFING_MINUTES_BEFORE] ?: 45).coerceIn(15, 120),
            prioritySubjects = prioritySubjects,
            subjectGradeMaxOverrides = subjectGradeMaxOverrides,
            subjectNotificationSounds = subjectNotificationSounds,
            liveLessonTimerEnabled = prefs[KEY_LIVE_LESSON_TIMER_ENABLED] ?: false,
            lessonTimerAccentArgb = prefs[KEY_LESSON_TIMER_ACCENT_ARGB] ?: 0xFF2563EB.toInt(),
            syncIntervalMinutes = (prefs[KEY_SYNC_INTERVAL_MINUTES] ?: 60).coerceIn(30, 180),
            quietHoursEnabled = prefs[KEY_QUIET_HOURS_ENABLED] ?: true,
            quietDuringLessonsEnabled = prefs[KEY_QUIET_DURING_LESSONS] ?: false,
            quietHoursStartMinutes = (prefs[KEY_QUIET_START_MINUTES] ?: (22 * 60)).coerceIn(0, 1439),
            quietHoursEndMinutes = (prefs[KEY_QUIET_END_MINUTES] ?: (7 * 60 + 30)).coerceIn(0, 1439),
            workTypeWeights = workTypeWeights,
            useDefaultTypeWeights = prefs[KEY_USE_DEFAULT_TYPE_WEIGHTS] ?: true,
            subjectTargets = subjectTargets,
            advancedModeEnabled = prefs[KEY_ADVANCED_MODE] ?: false,
            hiddenTabs = decodeHiddenTabs(prefs[KEY_HIDDEN_TABS]),
            launcherIconPreset = prefs[KEY_LAUNCHER_ICON_PRESET] ?: "classic",
            customBellsEnabled = prefs[KEY_CUSTOM_BELLS_ENABLED] ?: false,
            customBells = customBells,
            customBellDurationMinutes = (prefs[KEY_CUSTOM_BELL_DURATION] ?: 45).coerceIn(25, 60),
            customBreakDurationMinutes = (prefs[KEY_CUSTOM_BREAK_DURATION] ?: 10).coerceIn(5, 30),
            bellProfiles = bellProfiles,
            saturdayProfileId = prefs[KEY_SATURDAY_PROFILE_ID],
            widgetShowOnlyUndoneHomework = prefs[KEY_WIDGET_SHOW_ONLY_UNDONE_HW] ?: false,
            widgetConfigs = widgetConfigs,
            autoCheckUpdatesEnabled = prefs[KEY_AUTO_CHECK_UPDATES] ?: true,
            lastUpdateCheckEpochMillis = prefs[KEY_LAST_UPDATE_CHECK] ?: 0L,
            colorblindShapesEnabled = prefs[KEY_COLORBLIND_SHAPES] ?: false,
            onboardingCompleted = prefs[KEY_ONBOARDING_COMPLETED] ?: false,
        )
    }

    private fun decodeHiddenTabs(raw: String?): Set<String> =
        raw?.let {
            runCatching { prefsJson.decodeFromString<Set<String>>(it) }
                .onFailure { e -> ParseDiagnostics.report("UserPreferencesStore", "hiddenTabs", e) }
                .getOrNull()
        }.orEmpty()

    private fun sanitizeRoundingThreshold(value: Double?): Double =
        value?.takeIf { it.isFinite() }?.coerceIn(4.40, 4.85) ?: 4.50

    private inline fun <reified V> decodeMap(raw: String?, field: String = "map"): Map<String, V> =
        raw?.let {
            try {
                prefsJson.decodeFromString<Map<String, V>>(it)
            } catch (e: Exception) {
                ParseDiagnostics.report("UserPreferencesStore", field, e)
                null
            }
        }.orEmpty()

    suspend fun getPreferences(): UserPreferences = preferencesFlow.first()

    suspend fun restoreBackupSettings(
        weights: Map<String, Double>,
        priorities: Set<String>,
        sounds: Map<String, String>,
        targets: Map<String, Int>,
    ): Int {
        var skipped = 0
        dataStore.edit { prefs ->
            // Пустая сохранённая коллекция тоже отражает выбор пользователя.
            fun restore(key: Preferences.Key<String>, value: String) {
                val current = prefs[key]
                if (current == null) prefs[key] = value
                else if (current != value) skipped++
            }
            restore(KEY_WORK_TYPE_WEIGHTS, prefsJson.encodeToString(weights))
            restore(KEY_PRIORITY_SUBJECTS, prefsJson.encodeToString(priorities))
            restore(KEY_SUBJECT_SOUNDS, prefsJson.encodeToString(sounds))
            restore(KEY_SUBJECT_TARGETS, prefsJson.encodeToString(targets))
        }
        return skipped
    }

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
        dataStore.edit { it[KEY_ROUNDING_THRESHOLD] = sanitizeRoundingThreshold(threshold) }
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
            if (maxValue == null || maxValue !in 1..5) {
                it.remove(KEY_NOTIFY_GRADE_MAX_VALUE)
            } else {
                it[KEY_NOTIFY_GRADE_MAX_VALUE] = maxValue
            }
        }
    }

    suspend fun setMorningBriefing(enabled: Boolean, minutesBefore: Int? = null) {
        dataStore.edit {
            it[KEY_MORNING_BRIEFING_ENABLED] = enabled
            if (minutesBefore != null) {
                it[KEY_MORNING_BRIEFING_MINUTES_BEFORE] = minutesBefore.coerceIn(15, 120)
            }
        }
    }

    suspend fun setPrioritySubjects(subjects: Set<String>) {
        dataStore.edit { prefs ->
            prefs[KEY_PRIORITY_SUBJECTS] = prefsJson.encodeToString(subjects.filter { it.isNotBlank() }.toSet())
        }
    }

    suspend fun togglePrioritySubject(subjectId: String) {
        if (subjectId.isBlank()) return
        dataStore.edit { prefs ->
            val current = prefs[KEY_PRIORITY_SUBJECTS]
                ?.let {
                    runCatching { prefsJson.decodeFromString<Set<String>>(it) }
                        .onFailure { e -> ParseDiagnostics.report("UserPreferencesStore", "prioritySubjects", e) }
                        .getOrNull()
                }
                ?.toMutableSet()
                ?: mutableSetOf()
            if (!current.add(subjectId)) current.remove(subjectId)
            prefs[KEY_PRIORITY_SUBJECTS] = prefsJson.encodeToString(current)
        }
    }

    suspend fun setSubjectGradeMaxOverride(subjectId: String, maxValue: Int?) {
        if (subjectId.isBlank()) return
        dataStore.edit { prefs ->
            val current = decodeMap<Int>(prefs[KEY_SUBJECT_GRADE_MAX]).toMutableMap()
            if (maxValue == null || maxValue !in 1..5) current.remove(subjectId) else current[subjectId] = maxValue
            prefs[KEY_SUBJECT_GRADE_MAX] = prefsJson.encodeToString(current)
        }
    }

    suspend fun setSubjectNotificationSound(subjectId: String, soundUri: String?) {
        if (subjectId.isBlank()) return
        dataStore.edit { prefs ->
            val current = decodeMap<String>(prefs[KEY_SUBJECT_SOUNDS]).toMutableMap()
            if (soundUri.isNullOrBlank()) current.remove(subjectId) else current[subjectId] = soundUri
            prefs[KEY_SUBJECT_SOUNDS] = prefsJson.encodeToString(current)
        }
    }

    suspend fun setSubjectTarget(subjectId: String, targetGrade: Int?) {
        if (subjectId.isBlank()) return
        dataStore.edit { prefs ->
            val current = decodeMap<Int>(prefs[KEY_SUBJECT_TARGETS]).toMutableMap()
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

    suspend fun setSaturdayProfileId(profileId: String?) {
        dataStore.edit {
            if (profileId.isNullOrBlank()) it.remove(KEY_SATURDAY_PROFILE_ID) else it[KEY_SATURDAY_PROFILE_ID] = profileId
        }
    }

    suspend fun saveBellProfiles(profiles: List<BellProfile>) {
        if (profiles.isEmpty()) return
        dataStore.edit { it[KEY_BELL_PROFILES] = prefsJson.encodeToString(profiles) }
    }

    suspend fun setWidgetShowOnlyUndoneHomework(onlyUndone: Boolean) {
        dataStore.edit { it[KEY_WIDGET_SHOW_ONLY_UNDONE_HW] = onlyUndone }
    }

    suspend fun setAutoCheckUpdatesEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_CHECK_UPDATES] = enabled }
    }

    suspend fun setLastUpdateCheckEpochMillis(millis: Long) {
        dataStore.edit { it[KEY_LAST_UPDATE_CHECK] = millis }
    }

    suspend fun setColorblindShapesEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_COLORBLIND_SHAPES] = enabled }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { it[KEY_ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setWidgetInstanceConfig(appWidgetId: Int, config: WidgetInstanceConfig) {
        dataStore.edit { prefs ->
            val current = decodeMap<WidgetInstanceConfig>(prefs[KEY_WIDGET_CONFIGS]).toMutableMap()
            current[appWidgetId.toString()] = config
            prefs[KEY_WIDGET_CONFIGS] = prefsJson.encodeToString(current)
        }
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

    suspend fun setLessonTimerAccentArgb(argb: Int) {
        dataStore.edit { it[KEY_LESSON_TIMER_ACCENT_ARGB] = argb }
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
            val current = decodeMap<Double>(prefs[KEY_WORK_TYPE_WEIGHTS]).toMutableMap()
            if (weight == null || !weight.isFinite() || weight <= 0.0) {
                current.remove(key)
            } else {
                current[key] = weight.coerceIn(0.5, 5.0)
            }
            prefs[KEY_WORK_TYPE_WEIGHTS] = prefsJson.encodeToString(current)
        }
    }

    suspend fun replaceWorkTypeWeights(
        weights: Map<String, Double>,
        useDefaults: Boolean = true,
    ) {
        val sanitized = linkedMapOf<String, Double>()
        for ((rawKey, value) in weights) {
            val key = WorkTypeWeights.normalize(rawKey)
            if (key.isEmpty() || !value.isFinite() || value <= 0.0) continue
            sanitized[key] = value.coerceIn(0.5, 5.0)
        }
        dataStore.edit { prefs ->
            if (sanitized.isEmpty()) {
                prefs.remove(KEY_WORK_TYPE_WEIGHTS)
            } else {
                prefs[KEY_WORK_TYPE_WEIGHTS] = prefsJson.encodeToString(sanitized)
            }
            prefs[KEY_USE_DEFAULT_TYPE_WEIGHTS] = useDefaults
        }
    }

    suspend fun resetWorkTypeWeights(disableDefaults: Boolean = false) {
        dataStore.edit {
            it.remove(KEY_WORK_TYPE_WEIGHTS)
            if (disableDefaults) {
                it[KEY_USE_DEFAULT_TYPE_WEIGHTS] = false
            }
        }
    }

    suspend fun setAdvancedModeEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_ADVANCED_MODE] = enabled }
    }

    suspend fun toggleHiddenTab(tabName: String) {
        dataStore.edit { prefs ->
            val current = decodeHiddenTabs(prefs[KEY_HIDDEN_TABS])
            val updated = if (tabName in current) current - tabName else current + tabName
            prefs[KEY_HIDDEN_TABS] = prefsJson.encodeToString(updated)
        }
    }

    suspend fun setLauncherIconPreset(preset: String) {
        dataStore.edit { it[KEY_LAUNCHER_ICON_PRESET] = preset }
    }

    suspend fun setCustomBellsEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_CUSTOM_BELLS_ENABLED] = enabled }
    }

    suspend fun setQuietDuringLessonsEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_QUIET_DURING_LESSONS] = enabled }
    }

    suspend fun setCustomBells(slots: List<BellSlot>) {
        if (slots.isEmpty()) return
        val normalized = slots
            .sortedBy { it.number }
            .map {
                val start = it.startMinutes.coerceIn(0, 1438)
                val end = it.endMinutes.coerceIn(start + 1, 1439)
                it.copy(startMinutes = start, endMinutes = end)
            }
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
        val KEY_MORNING_BRIEFING_ENABLED = booleanPreferencesKey("morning_briefing_enabled")
        val KEY_MORNING_BRIEFING_MINUTES_BEFORE = intPreferencesKey("morning_briefing_minutes_before")
        val KEY_PRIORITY_SUBJECTS = stringPreferencesKey("priority_subjects_json")
        val KEY_SUBJECT_GRADE_MAX = stringPreferencesKey("subject_grade_max_json")
        val KEY_SUBJECT_SOUNDS = stringPreferencesKey("subject_notification_sounds_json")
        val KEY_LIVE_LESSON_TIMER_ENABLED = booleanPreferencesKey("live_lesson_timer_enabled")
        val KEY_LESSON_TIMER_ACCENT_ARGB = intPreferencesKey("lesson_timer_accent_argb")
        val KEY_SYNC_INTERVAL_MINUTES = intPreferencesKey("sync_interval_minutes")
        val KEY_QUIET_HOURS_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
        val KEY_QUIET_DURING_LESSONS = booleanPreferencesKey("quiet_during_lessons_enabled")
        val KEY_QUIET_START_MINUTES = intPreferencesKey("quiet_hours_start_minutes")
        val KEY_QUIET_END_MINUTES = intPreferencesKey("quiet_hours_end_minutes")
        val KEY_WORK_TYPE_WEIGHTS = stringPreferencesKey("work_type_weights")
        val KEY_USE_DEFAULT_TYPE_WEIGHTS = booleanPreferencesKey("use_default_type_weights")
        val KEY_SUBJECT_TARGETS = stringPreferencesKey("subject_targets_json")
        val KEY_ADVANCED_MODE = booleanPreferencesKey("advanced_mode_enabled")
        val KEY_HIDDEN_TABS = stringPreferencesKey("hidden_tabs_json")
        val KEY_LAUNCHER_ICON_PRESET = stringPreferencesKey("launcher_icon_preset")
        val KEY_CUSTOM_BELLS_ENABLED = booleanPreferencesKey("custom_bells_enabled")
        val KEY_CUSTOM_BELLS = stringPreferencesKey("custom_bells_json")
        val KEY_CUSTOM_BELL_DURATION = intPreferencesKey("custom_bell_duration_min")
        val KEY_CUSTOM_BREAK_DURATION = intPreferencesKey("custom_break_duration_min")
        val KEY_BELL_PROFILES = stringPreferencesKey("bell_profiles_json")
        val KEY_SATURDAY_PROFILE_ID = stringPreferencesKey("saturday_profile_id")
        val KEY_WIDGET_SHOW_ONLY_UNDONE_HW = booleanPreferencesKey("widget_show_only_undone_hw")
        val KEY_WIDGET_CONFIGS = stringPreferencesKey("widget_configs_json")
        val KEY_AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates_enabled")
        val KEY_LAST_UPDATE_CHECK = longPreferencesKey("last_update_check_epoch_ms")
        val KEY_COLORBLIND_SHAPES = booleanPreferencesKey("colorblind_shapes_enabled")
        val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
    }
}
