package ru.granit.diary.sync

import java.time.LocalTime

/**
 * Проверяет, попадает ли текущее время в интервал «Тихих часов».
 * Корректно обрабатывает переход через полночь (например, 22:00–07:30).
 */
object QuietHoursChecker {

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
