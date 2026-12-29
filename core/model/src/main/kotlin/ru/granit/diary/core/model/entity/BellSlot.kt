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
