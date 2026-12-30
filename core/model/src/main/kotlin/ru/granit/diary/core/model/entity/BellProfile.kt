package ru.granit.diary.core.model.entity

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.Serializable

/**
 * Профиль расписания звонков (обычный день, сокращённый, суббота, экзамены и т.д.).
 */
@Serializable
data class BellProfile(
    val id: String,
    val name: String,
    val slots: List<BellSlot>,
    val isDefault: Boolean = false,
) {
    /**
     * Отображаемое имя профиля с нормализацией старого названия «Суббота» → «Укороченные (40 мин)».
     */
    fun displayName(): String =
        if (id == ID_SATURDAY && name == "Суббота") "Укороченные (40 мин)" else name

    /**
     * Короткая читаемая сводка расписания звонков профиля, например «08:30–09:10 · 40 мин · 6 ур.».
     */
    fun shortScheduleSummary(): String {
        val first = slots.minByOrNull { it.number } ?: return "нет уроков"
        val duration = (first.endMinutes - first.startMinutes).coerceAtLeast(0)
        fun fmt(m: Int): String = "%02d:%02d".format(m / 60, m % 60)
        return "${fmt(first.startMinutes)}–${fmt(first.endMinutes)} · $duration мин · ${slots.size} ур."
    }

    companion object {
        const val ID_STANDARD = "standard"
        const val ID_SHORT = "short"
        const val ID_SATURDAY = "saturday"
        const val ID_SECOND_SHIFT = "second_shift"
        const val ID_EXAMS = "exams"

        fun builtIn(): List<BellProfile> = listOf(
            BellProfile(
                id = ID_STANDARD,
                name = "Обычный день",
                slots = BellPresets.STANDARD,
                isDefault = true,
            ),
            BellProfile(
                id = ID_SHORT,
                name = "Сокращённый день",
                slots = BellPresets.SHORTENED,
            ),
            BellProfile(
                id = ID_SECOND_SHIFT,
                name = "Вторая смена",
                slots = BellPresets.SECOND_SHIFT,
            ),
            BellProfile(
                id = ID_SATURDAY,
                name = "Укороченные (40 мин)",
                slots = BellPresets.STANDARD.take(6).map { slot ->
                    val startMin = (slot.startMinutes - 30).coerceAtLeast(8 * 60)
                    slot.copy(
                        startMinutes = startMin,
                        endMinutes = startMin + 40,
                    )
                },
            ),
            BellProfile(
                id = ID_EXAMS,
                name = "Экзамены / ВПР",
                slots = listOf(
                    BellSlot(1, 9 * 60, 10 * 60 + 30),
                    BellSlot(2, 11 * 60, 12 * 60 + 30),
                    BellSlot(3, 13 * 60, 14 * 60 + 30),
                ),
            ),
        )

        fun resolveForDate(
            date: LocalDate,
            profiles: List<BellProfile>,
            dateOverrides: Map<Long, String>,
            saturdayProfileId: String? = null,
        ): BellProfile? {
            if (profiles.isEmpty()) return null
            val byId = profiles.associateBy { it.id }
            dateOverrides[date.toEpochDay()]?.let { id ->
                byId[id]?.let { return it }
            }
            if (date.dayOfWeek == DayOfWeek.SATURDAY && saturdayProfileId != null) {
                byId[saturdayProfileId]?.let { return it }
            }
            return profiles.firstOrNull { it.isDefault } ?: profiles.first()
        }

        fun applyProfile(lessons: List<Lesson>, profile: BellProfile?): List<Lesson> {
            if (profile == null || profile.slots.isEmpty()) return lessons
            val slotMap = profile.slots.associateBy { it.number }
            return lessons.map { lesson ->
                val slot = slotMap[lesson.number] ?: return@map lesson
                lesson.copy(
                    startTime = LocalTime.ofSecondOfDay((slot.startMinutes.coerceIn(0, 1439)) * 60L),
                    endTime = LocalTime.ofSecondOfDay((slot.endMinutes.coerceIn(0, 1439)) * 60L),
                )
            }
        }
    }
}
