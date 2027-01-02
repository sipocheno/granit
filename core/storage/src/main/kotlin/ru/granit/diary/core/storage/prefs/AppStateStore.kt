package ru.granit.diary.core.storage.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.appStateDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "granit_app_state",
)

@Serializable
data class WallpaperPrefsState(
    val themeName: String? = null,
    val orientationName: String? = null,
    val useNextWeek: Boolean = false,
    val showRooms: Boolean = true,
    val showTeachers: Boolean = false,
    val showTimes: Boolean = true,
    val highlightToday: Boolean = true,
)

/**
 * Единое DataStore-хранилище служебного состояния приложения (замена разрозненных `SharedPreferences`):
 * последняя просмотренная версия «Что нового», пропущенная версия обновления,
 * дата отправки утреннего брифинга, черновики калькулятора оценок и настройки конструктора обоев.
 */
class AppStateStore(private val context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val dataStore get() = context.appStateDataStore

    val lastSeenVersionFlow: Flow<String?> = dataStore.data.map { it[KEY_LAST_SEEN_VERSION] }
    val skippedUpdateVersionFlow: Flow<String?> = dataStore.data.map { it[KEY_SKIPPED_UPDATE_VERSION] }

    suspend fun getLastSeenVersion(): String? = dataStore.data.first()[KEY_LAST_SEEN_VERSION]

    suspend fun setLastSeenVersion(version: String) {
        dataStore.edit { it[KEY_LAST_SEEN_VERSION] = version }
    }

    suspend fun getSkippedUpdateVersion(): String? = dataStore.data.first()[KEY_SKIPPED_UPDATE_VERSION]

    suspend fun setSkippedUpdateVersion(version: String?) {
        dataStore.edit { prefs ->
            if (version == null) prefs.remove(KEY_SKIPPED_UPDATE_VERSION)
            else prefs[KEY_SKIPPED_UPDATE_VERSION] = version
        }
    }

    private fun gradesKey(studentId: String) = stringSetPreferencesKey("loaded_grades_$studentId")

    suspend fun hasLoadedGrades(studentId: String, from: Long, to: Long): Boolean =
        dataStore.data.first()[gradesKey(studentId)].orEmpty().any { range ->
            val start = range.substringBefore(':').toLongOrNull()
            val end = range.substringAfter(':').toLongOrNull()
            start != null && end != null && start <= from && end >= to
        }

    suspend fun markGradesLoaded(studentId: String, from: Long, to: Long) {
        val key = gradesKey(studentId)
        dataStore.edit { it[key] = it[key].orEmpty() + "$from:$to" }
    }

    suspend fun clearLoadedGrades() {
        dataStore.edit { prefs ->
            prefs.asMap().keys.filter { it.name.startsWith("loaded_grades_") }.forEach { prefs.remove(it) }
        }
    }

    private fun pendingKey(studentId: String) = stringSetPreferencesKey("pending_notifications_$studentId")

    suspend fun pendingNotifications(studentId: String): Set<String> =
        dataStore.data.first()[pendingKey(studentId)].orEmpty()

    suspend fun addPendingNotifications(studentId: String, ids: Collection<String>) {
        if (ids.isEmpty()) return
        val key = pendingKey(studentId)
        dataStore.edit { it[key] = it[key].orEmpty() + ids }
    }

    suspend fun clearPendingNotifications(studentId: String, ids: Set<String>) {
        val key = pendingKey(studentId)
        dataStore.edit { it[key] = it[key].orEmpty() - ids }
    }

    suspend fun clearAllPendingNotifications() {
        dataStore.edit { prefs ->
            prefs.asMap().keys.filter { it.name.startsWith("pending_notifications_") }.forEach { prefs.remove(it) }
        }
    }

    suspend fun getLastBriefingEpochDay(studentId: String): Long =
        dataStore.data.first()[longPreferencesKey("briefing_last_day_$studentId")] ?: -1L

    suspend fun setLastBriefingEpochDay(studentId: String, epochDay: Long) {
        dataStore.edit { it[longPreferencesKey("briefing_last_day_$studentId")] = epochDay }
    }

    suspend fun getLastDigestEpochDay(studentId: String): Long =
        dataStore.data.first()[longPreferencesKey("digest_last_day_$studentId")] ?: -1L

    suspend fun setLastDigestEpochDay(studentId: String, epochDay: Long) {
        dataStore.edit { it[longPreferencesKey("digest_last_day_$studentId")] = epochDay }
    }

    suspend fun getLastBriefingRunAtMillis(): Long =
        dataStore.data.first()[KEY_BRIEFING_SCHEDULED_AT_MS] ?: -1L

    suspend fun setLastBriefingRunAtMillis(millis: Long) {
        dataStore.edit {
            if (millis < 0L) it.remove(KEY_BRIEFING_SCHEDULED_AT_MS)
            else it[KEY_BRIEFING_SCHEDULED_AT_MS] = millis
        }
    }

    suspend fun getCalculatorDraft(key: String): String? =
        dataStore.data.first()[stringPreferencesKey("calc_draft_$key")]

    suspend fun setCalculatorDraft(key: String, encoded: String?) {
        val prefKey = stringPreferencesKey("calc_draft_$key")
        dataStore.edit { prefs ->
            if (encoded.isNullOrBlank()) prefs.remove(prefKey)
            else prefs[prefKey] = encoded
        }
    }

    suspend fun getWallpaperState(): WallpaperPrefsState {
        val raw = dataStore.data.first()[KEY_WALLPAPER_STATE] ?: return WallpaperPrefsState()
        return runCatching { json.decodeFromString<WallpaperPrefsState>(raw) }.getOrDefault(WallpaperPrefsState())
    }

    suspend fun saveWallpaperState(state: WallpaperPrefsState) {
        dataStore.edit { it[KEY_WALLPAPER_STATE] = json.encodeToString(state) }
    }

    private companion object {
        val KEY_LAST_SEEN_VERSION = stringPreferencesKey("last_seen_version")
        val KEY_SKIPPED_UPDATE_VERSION = stringPreferencesKey("skipped_update_version")
        val KEY_WALLPAPER_STATE = stringPreferencesKey("wallpaper_state_json")
        val KEY_BRIEFING_SCHEDULED_AT_MS = longPreferencesKey("briefing_scheduled_at_ms")
    }
}
