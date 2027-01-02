package ru.granit.diary.sync

import java.time.LocalTime

/**
 * Проверяет, попадает ли текущее время в интервал «Тихих часов».
 * Корректно обрабатывает переход через полночь (например, 22:00–07:30).
 */
object QuietHoursChecker {
    suspend fun isQuietNow(
        repository: ru.granit.diary.data.DiaryRepository,
        prefs: ru.granit.diary.core.storage.prefs.UserPreferences,
        studentId: String,
        now: java.time.LocalDateTime,
    ): Boolean = isQuietTime(
        now.toLocalTime(), prefs.quietHoursEnabled, prefs.quietHoursStartMinutes, prefs.quietHoursEndMinutes,
    ) || (prefs.quietDuringLessonsEnabled && repository.getLessonsForDate(studentId, now.toLocalDate())
        .any { !it.isCancelled && it.isOngoingAt(now.toLocalTime()) })

    suspend fun nextAllowedTime(
        repository: ru.granit.diary.data.DiaryRepository,
        prefs: ru.granit.diary.core.storage.prefs.UserPreferences,
        studentId: String,
        now: java.time.LocalDateTime,
    ): java.time.LocalDateTime? {
        if (!isQuietNow(repository, prefs, studentId, now)) return null
        var candidate = now
        if (isQuietTime(candidate.toLocalTime(), prefs.quietHoursEnabled, prefs.quietHoursStartMinutes, prefs.quietHoursEndMinutes)) {
            val endMin = prefs.quietHoursEndMinutes.coerceIn(0, 1439)
            var endDt = candidate.toLocalDate().atTime(LocalTime.of(endMin / 60, endMin % 60))
            if (!endDt.isAfter(candidate)) endDt = endDt.plusDays(1)
            candidate = endDt
        }
        if (prefs.quietDuringLessonsEnabled) {
            val lessons = repository.getLessonsForDate(studentId, candidate.toLocalDate())
                .filter { !it.isCancelled }
                .sortedBy { it.startTime }
            for (lesson in lessons) {
                val end = lesson.endTime ?: continue
                if (lesson.isOngoingAt(candidate.toLocalTime())) {
                    val lessonEnd = candidate.toLocalDate().atTime(end)
                    if (lessonEnd.isAfter(candidate)) candidate = lessonEnd
                }
            }
        }
        return if (candidate.isAfter(now)) candidate else now.plusMinutes(15)
    }


    fun isQuietTime(
        now: LocalTime,
        enabled: Boolean,
        startMinutes: Int,
        endMinutes: Int,
    ): Boolean {
        if (!enabled) return false
        val current = now.hour * 60 + now.minute
        val start = startMinutes.coerceIn(0, 1439)
        val end = endMinutes.coerceIn(0, 1439)
        if (start == end) return false

        return if (start < end) {
            current in start until end
        } else {
            // Интервал через полночь: [start..24:00) U [00:00..end)
            current >= start || current < end
        }
    }
}
