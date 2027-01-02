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

    suspend fun shiftBellSlot(number: Int, deltaMinutes: Int): Boolean {
        val current = preferencesStore.getPreferences().customBells.toMutableList()
        val idx = current.indexOfFirst { it.number == number }
        if (idx < 0) return false
        val slot = current[idx]
        val duration = (slot.endMinutes - slot.startMinutes).coerceAtLeast(5)
        val newStart = (slot.startMinutes + deltaMinutes).coerceIn(7 * 60, (22 * 60 - duration).coerceAtLeast(7 * 60))
        val newEnd = newStart + duration
        if (current.any { it.number != number && newStart < it.endMinutes && newEnd > it.startMinutes }) return false
        current[idx] = slot.copy(startMinutes = newStart, endMinutes = newEnd)
        preferencesStore.setCustomBells(current)
        preferencesStore.setCustomBellsEnabled(true)
        notifyScheduleChanged()
        return true
    }

    suspend fun setBellDurations(lessonMinutes: Int, breakMinutes: Int): Boolean {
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
        if (generated.size < prefs.customBells.size.coerceAtLeast(8)) return false
        preferencesStore.setCustomBellDurations(safeLesson, safeBreak)
        preferencesStore.setCustomBells(generated)
        preferencesStore.setCustomBellsEnabled(true)
        notifyScheduleChanged()
        return true
    }

    suspend fun setSaturdayProfileId(profileId: String?) {
        preferencesStore.setSaturdayProfileId(profileId)
        notifyScheduleChanged()
    }

    suspend fun setBellProfileForDate(
        date: LocalDate,
        profileId: String?,
    ): String {
        repository.setBellProfileForDate(date, profileId)
        notifyScheduleChanged()
        return if (profileId == null) {
            "Удалён профиль на ${DateFormatting.dayMonthShort(date)}"
        } else {
            "Профиль применён на ${DateFormatting.dayMonthShort(date)}"
        }
    }

}
