package ru.granit.diary.feature.settings

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.net.toUri
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.sync.EveningDigestScheduler
import ru.granit.diary.sync.LessonAlarmScheduler
import ru.granit.diary.sync.NotificationHelper
import ru.granit.diary.sync.SyncScheduler
import ru.granit.diary.widget.WidgetDataReader

/**
 * Координатор уведомлений, тихих часов, утреннего/вечернего дайджеста и живого таймера урока.
 */
internal class NotificationSettingsCoordinator(
    private val appContext: Context,
    private val preferencesStore: UserPreferencesStore,
) {
    fun sendTestNotification(): String =
        if (NotificationHelper(appContext).showTestNotification()) {
            "Тестовое уведомление отправлено"
        } else {
            "Нет разрешения на уведомления — включите его в настройках системы"
        }

    fun openBatteryOptimizationSettings(): String? {
        val pkgUri = "package:${appContext.packageName}".toUri()
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            appContext.startActivity(intent)
            null
        } catch (_: Exception) {
            "Не удалось открыть настройки приложения"
        }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        preferencesStore.setNotificationsEnabled(enabled)
        val interval = preferencesStore.getPreferences().syncIntervalMinutes
        SyncScheduler.schedule(appContext, enabled = enabled, intervalMinutes = interval)
        val prefs = preferencesStore.getPreferences()
        EveningDigestScheduler.schedule(appContext, enabled && prefs.eveningDigestEnabled, prefs.eveningDigestMinutes)
        LessonAlarmScheduler.scheduleNext(appContext)
        if (!enabled) NotificationHelper(appContext).cancelLessonTimerNotification()
    }

    suspend fun setSyncIntervalMinutes(minutes: Int) {
        preferencesStore.setSyncIntervalMinutes(minutes)
        val enabled = preferencesStore.getPreferences().notificationsEnabled
        SyncScheduler.schedule(appContext, enabled = enabled, intervalMinutes = minutes)
    }

    suspend fun setEveningDigest(enabled: Boolean, minutes: Int? = null) {
        preferencesStore.setEveningDigest(enabled, minutes)
        val prefs = preferencesStore.getPreferences()
        EveningDigestScheduler.schedule(appContext, prefs.notificationsEnabled && prefs.eveningDigestEnabled, prefs.eveningDigestMinutes)
    }

    suspend fun setLessonTimerAccentArgb(argb: Int) {
        preferencesStore.setLessonTimerAccentArgb(argb)
        val prefs = preferencesStore.getPreferences()
        if (prefs.liveLessonTimerEnabled && prefs.notificationsEnabled) {
            val snap = WidgetDataReader.loadNextLesson()
            val progress = WidgetDataReader.computeCurrentLessonProgressPercent()
            if (snap.isInProgress || progress != null) {
                NotificationHelper(appContext).updateLessonTimerNotification(snap, progress, argb)
            }
        }
    }

    suspend fun setLiveLessonTimer(enabled: Boolean): String? {
        preferencesStore.setLiveLessonTimerEnabled(enabled)
        val helper = NotificationHelper(appContext)
        LessonAlarmScheduler.scheduleNext(appContext)
        LessonAlarmScheduler.refreshTimerIfNeeded(appContext, helper)
        return if (enabled && preferencesStore.getPreferences().notificationsEnabled &&
            !WidgetDataReader.loadNextLesson().isInProgress
        ) {
            "Таймер включён — появится во время урока"
        } else {
            null
        }
    }
}
