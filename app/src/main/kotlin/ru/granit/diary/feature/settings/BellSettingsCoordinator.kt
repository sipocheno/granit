package ru.granit.diary.feature.settings

import android.content.Context
import java.time.LocalDate
import ru.granit.diary.core.model.entity.BellPresets
import ru.granit.diary.core.model.entity.BellSlot
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.sync.LessonAlarmScheduler
import ru.granit.diary.widget.WidgetUpdater

/**
 * Координатор настроек звонков, профилей субботы и привязок профилей к датам календаря.
 */
internal class BellSettingsCoordinator(
    private val appContext: Context,
    private val repository: DiaryRepository,
    private val preferencesStore: UserPreferencesStore,
) {
    private var lastRemovedBellDate: Pair<LocalDate, String>? = null

    private suspend fun notifyScheduleChanged() {
        WidgetUpdater.refreshAll(appContext)
        LessonAlarmScheduler.scheduleNext(appContext)
    }

    suspend fun setCustomBellsEnabled(enabled: Boolean) {
        preferencesStore.setCustomBellsEnabled(enabled)
        notifyScheduleChanged()
    }

    suspend fun applyBellPreset(slots: List<BellSlot>) {
        preferencesStore.setCustomBells(slots)
        preferencesStore.setCustomBellsEnabled(true)
        notifyScheduleChanged()
    }

    suspend fun shiftBellSlot(number: Int, deltaMinutes: Int) {
        val current = preferencesStore.getPreferences().customBells.toMutableList()
        val idx = current.indexOfFirst { it.number == number }
        if (idx < 0) return
        val slot = current[idx]
        val duration = (slot.endMinutes - slot.startMinutes).coerceIn(25, 60)
        val newStart = (slot.startMinutes + deltaMinutes).coerceIn(7 * 60, 22 * 60)
        current[idx] = slot.copy(startMinutes = newStart, endMinutes = (newStart + duration).coerceAtMost(23 * 60))
        preferencesStore.setCustomBells(current)
        preferencesStore.setCustomBellsEnabled(true)
        notifyScheduleChanged()
    }

    suspend fun setBellDurations(lessonMinutes: Int, breakMinutes: Int) {
        val prefs = preferencesStore.getPreferences()
        val firstStart = prefs.customBells.firstOrNull()?.startMinutes ?: (9 * 60)
        val safeLesson = lessonMinutes.coerceIn(25, 60)
        val safeBreak = breakMinutes.coerceIn(5, 30)
        val generated = BellPresets.generate(
            firstStartMinutes = firstStart,
            lessonDurationMinutes = safeLesson,
            breakDurationMinutes = safeBreak,
            count = prefs.customBells.size.coerceAtLeast(8),
        )
        preferencesStore.setCustomBellDurations(safeLesson, safeBreak)
        preferencesStore.setCustomBells(generated)
        preferencesStore.setCustomBellsEnabled(true)
        notifyScheduleChanged()
    }

    suspend fun setSaturdayProfileId(profileId: String?) {
        preferencesStore.setSaturdayProfileId(profileId)
        notifyScheduleChanged()
    }

    suspend fun setBellProfileForDate(
        date: LocalDate,
        profileId: String?,
        previousProfileId: String?,
    ): String {
        if (profileId == null && previousProfileId != null) {
            lastRemovedBellDate = date to previousProfileId
        }
        repository.setBellProfileForDate(date, profileId)
        notifyScheduleChanged()
        return if (profileId == null) {
            "Удалён профиль на ${DateFormatting.dayMonthShort(date)}"
        } else {
            "Профиль применён на ${DateFormatting.dayMonthShort(date)}"
        }
    }

    fun hasUndo(): Boolean = lastRemovedBellDate != null

    fun takeLastRemoved(): Pair<LocalDate, String>? {
        val pair = lastRemovedBellDate
        lastRemovedBellDate = null
        return pair
    }
}
