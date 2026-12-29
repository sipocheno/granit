package ru.granit.diary.core.model.calculator

import kotlin.test.Test
import kotlin.test.assertEquals

class RussianPluralTest {

    @Test
    fun `fives nominative pluralization handles 1, 2-4, 5-20 and compounds`() {
        assertEquals("0 пятёрок", RussianPlural.fives(0))
        assertEquals("1 пятёрка", RussianPlural.fives(1))
        assertEquals("2 пятёрки", RussianPlural.fives(2))
        assertEquals("4 пятёрки", RussianPlural.fives(4))
        assertEquals("5 пятёрок", RussianPlural.fives(5))
        assertEquals("11 пятёрок", RussianPlural.fives(11))
        assertEquals("12 пятёрок", RussianPlural.fives(12))
        assertEquals("14 пятёрок", RussianPlural.fives(14))
        assertEquals("21 пятёрка", RussianPlural.fives(21))
        assertEquals("22 пятёрки", RussianPlural.fives(22))
        assertEquals("25 пятёрок", RussianPlural.fives(25))
    }

    @Test
    fun `fives genitive pluralization handles needed hint cases`() {
        assertEquals("1 пятёрки", RussianPlural.fivesGenitive(1))
        assertEquals("2 пятёрок", RussianPlural.fivesGenitive(2))
        assertEquals("5 пятёрок", RussianPlural.fivesGenitive(5))
        assertEquals("11 пятёрок", RussianPlural.fivesGenitive(11))
        assertEquals("21 пятёрки", RussianPlural.fivesGenitive(21))
    }

    @Test
    fun `lessons and homeworks pluralization is correct`() {
        assertEquals("1 урок", RussianPlural.lessons(1))
        assertEquals("3 урока", RussianPlural.lessons(3))
        assertEquals("5 уроков", RussianPlural.lessons(5))
        assertEquals("11 уроков", RussianPlural.lessons(11))
        assertEquals("1 задание", RussianPlural.homeworks(1))
        assertEquals("4 задания", RussianPlural.homeworks(4))
        assertEquals("7 заданий", RussianPlural.homeworks(7))
    }

    @Test
    fun `fours and threes pluralization is correct`() {
        assertEquals("1 четвёрка", RussianPlural.fours(1))
        assertEquals("2 четвёрки", RussianPlural.fours(2))
        assertEquals("5 четвёрок", RussianPlural.fours(5))
        assertEquals("1 тройка", RussianPlural.threes(1))
        assertEquals("3 тройки", RussianPlural.threes(3))
        assertEquals("6 троек", RussianPlural.threes(6))
    }
}
