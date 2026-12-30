package ru.granit.diary.core.model.calculator

import kotlin.math.abs

/**
 * Утилита корректного русского склонения существительных с числительными.
 */
object RussianPlural {

    /**
     * Выбирает форму слова по правилам русского языка:
     * 1 → [one], 2..4 → [few], 0 / 5..20 → [many] (с учётом исключений 11..19).
     */
    fun form(count: Int, one: String, few: String, many: String): String {
        val mod100 = abs(count) % 100
        if (mod100 in 11..19) return many
        return when (abs(count) % 10) {
            1 -> one
            in 2..4 -> few
            else -> many
        }
    }

    /**
     * Форматирует число вместе со словом в нужном падеже/числе.
     */
    fun format(count: Int, one: String, few: String, many: String): String =
        "$count ${form(count, one, few, many)}"

    fun fives(count: Int): String = format(count, "пятёрка", "пятёрки", "пятёрок")
    fun fours(count: Int): String = format(count, "четвёрка", "четвёрки", "четвёрок")
    fun threes(count: Int): String = format(count, "тройка", "тройки", "троек")
    fun twos(count: Int): String = format(count, "двойка", "двойки", "двоек")
    fun ones(count: Int): String = format(count, "единица", "единицы", "единиц")

    /**
     * Родительный падеж для фраз вида «не хватает 1 пятёрки / 2 пятёрок / 5 пятёрок».
     */
    fun fivesGenitive(count: Int): String = format(count, "пятёрки", "пятёрок", "пятёрок")
    fun foursGenitive(count: Int): String = format(count, "четвёрки", "четвёрок", "четвёрок")
    fun threesGenitive(count: Int): String = format(count, "тройки", "троек", "троек")

    fun lessons(count: Int): String = format(count, "урок", "урока", "уроков")
    fun grades(count: Int): String = format(count, "оценка", "оценки", "оценок")
    fun absences(count: Int): String = format(count, "пропуск", "пропуска", "пропусков")
    fun lates(count: Int): String = format(count, "опоздание", "опоздания", "опозданий")
    fun remarks(count: Int): String = format(count, "замечание", "замечания", "замечаний")
    fun homeworks(count: Int): String = format(count, "задание", "задания", "заданий")
    fun minutes(count: Int): String = format(count, "минута", "минуты", "минут")
    fun hours(count: Int): String = format(count, "час", "часа", "часов")
    fun days(count: Int): String = format(count, "день", "дня", "дней")

    /**
     * Склонение названия оценки в именительном падеже по числовому значению (1..5).
     */
    fun gradeName(value: Int, count: Int): String = when (value) {
        5 -> fives(count)
        4 -> fours(count)
        3 -> threes(count)
        1 -> ones(count)
        else -> twos(count)
    }
}
