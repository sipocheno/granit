package ru.granit.diary.core.model.entity

import java.time.LocalTime
import kotlinx.serialization.Serializable

/**
 * Расписание звонка для одного урока (минуты от полуночи).
 */
@Serializable
data class BellSlot(
    val number: Int,
    val startMinutes: Int,
    val endMinutes: Int,
) {
    val startTime: LocalTime get() = LocalTime.ofSecondOfDay(startMinutes.coerceIn(0, 1439) * 60L)
    val endTime: LocalTime get() = LocalTime.ofSecondOfDay(endMinutes.coerceIn(0, 1439) * 60L)
}

object BellPresets {
    val STANDARD: List<BellSlot> = listOf(
        BellSlot(1, 9 * 60, 9 * 60 + 45),
        BellSlot(2, 9 * 60 + 55, 10 * 60 + 40),
        BellSlot(3, 10 * 60 + 55, 11 * 60 + 40),
        BellSlot(4, 11 * 60 + 55, 12 * 60 + 40),
        BellSlot(5, 13 * 60, 13 * 60 + 45),
        BellSlot(6, 13 * 60 + 55, 14 * 60 + 40),
        BellSlot(7, 14 * 60 + 50, 15 * 60 + 35),
        BellSlot(8, 15 * 60 + 45, 16 * 60 + 30),
    )

    val SHORTENED: List<BellSlot> = listOf(
        BellSlot(1, 9 * 60, 9 * 60 + 35),
        BellSlot(2, 9 * 60 + 45, 10 * 60 + 20),
        BellSlot(3, 10 * 60 + 30, 11 * 60 + 5),
        BellSlot(4, 11 * 60 + 15, 11 * 60 + 50),
        BellSlot(5, 12 * 60 + 5, 12 * 60 + 40),
        BellSlot(6, 12 * 60 + 50, 13 * 60 + 25),
        BellSlot(7, 13 * 60 + 35, 14 * 60 + 10),
        BellSlot(8, 14 * 60 + 20, 14 * 60 + 55),
    )

    val SECOND_SHIFT: List<BellSlot> = listOf(
        BellSlot(1, 13 * 60 + 30, 14 * 60 + 15),
        BellSlot(2, 14 * 60 + 25, 15 * 60 + 10),
        BellSlot(3, 15 * 60 + 25, 16 * 60 + 10),
        BellSlot(4, 16 * 60 + 25, 17 * 60 + 10),
        BellSlot(5, 17 * 60 + 20, 18 * 60 + 5),
        BellSlot(6, 18 * 60 + 15, 19 * 60),
        BellSlot(7, 19 * 60 + 10, 19 * 60 + 55),
        BellSlot(8, 20 * 60 + 5, 20 * 60 + 50),
    )

    fun generate(
        firstStartMinutes: Int,
        lessonDurationMinutes: Int,
        breakDurationMinutes: Int,
        count: Int = 8,
    ): List<BellSlot> {
        val safeStart = firstStartMinutes.coerceIn(7 * 60, 16 * 60)
        val safeDuration = lessonDurationMinutes.coerceIn(25, 60)
        val safeBreak = breakDurationMinutes.coerceIn(5, 30)
        var cursor = safeStart
        return (1..count.coerceIn(1, 10)).mapNotNull { num ->
            if (cursor > 22 * 60 || cursor + safeDuration > 23 * 60) return@mapNotNull null
            val start = cursor
            val end = start + safeDuration
            cursor = end + safeBreak
            BellSlot(number = num, startMinutes = start, endMinutes = end)
        }
    }

    /**
     * Автоматически определяет режим дня по фактическому времени уроков с портала.
     */
    fun detectScheduleHint(lessons: List<Lesson>): String? {
        val active = lessons.filter { !it.isCancelled }.sortedBy { it.number }
        if (active.isEmpty()) return null
        val firstStartMins = active.first().startTime?.toSecondOfDay()?.div(60)
        val durations = active.mapNotNull {
            val start = it.startTime ?: return@mapNotNull null
            val end = it.endTime ?: return@mapNotNull null
            (end.toSecondOfDay() - start.toSecondOfDay()) / 60
        }.filter { it in 20..60 }
        val avgDuration = durations.takeIf { it.isNotEmpty() }?.average()
        val isSecondShift = firstStartMins != null && firstStartMins >= 12 * 60 + 30
        val isShortened = avgDuration != null && avgDuration <= 38.0
        return when {
            isSecondShift && isShortened -> "Вторая смена · сокращённые"
            isSecondShift -> "Вторая смена"
            isShortened -> "Сокращённые уроки"
            else -> null
        }
    }

    fun applyToLessons(
        lessons: List<Lesson>,
        enabled: Boolean,
        slots: List<BellSlot>,
    ): List<Lesson> {
        if (!enabled || slots.isEmpty()) return lessons
        val byNumber = slots.associateBy { it.number }
        return lessons.map { lesson ->
            val slot = byNumber[lesson.number] ?: return@map lesson
            lesson.copy(startTime = slot.startTime, endTime = slot.endTime)
        }
    }
}
