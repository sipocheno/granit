package ru.granit.diary.sync

import java.time.LocalTime
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class QuietHoursCheckerTest {

    @Test
    fun `disabled quiet hours always returns false`() {
        assertFalse(QuietHoursChecker.isQuietTime(LocalTime.of(23, 0), enabled = false, startMinutes = 22 * 60, endMinutes = 7 * 60 + 30))
    }

    @Test
    fun `overnight range blocks late night and early morning`() {
        val start = 22 * 60 // 22:00
        val end = 7 * 60 + 30 // 07:30
        assertTrue(QuietHoursChecker.isQuietTime(LocalTime.of(22, 0), true, start, end))
        assertTrue(QuietHoursChecker.isQuietTime(LocalTime.of(23, 45), true, start, end))
        assertTrue(QuietHoursChecker.isQuietTime(LocalTime.of(3, 15), true, start, end))
        assertTrue(QuietHoursChecker.isQuietTime(LocalTime.of(7, 29), true, start, end))
        assertFalse(QuietHoursChecker.isQuietTime(LocalTime.of(7, 30), true, start, end))
        assertFalse(QuietHoursChecker.isQuietTime(LocalTime.of(14, 0), true, start, end))
    }

    @Test
    fun `same day range works correctly`() {
        val start = 13 * 60
        val end = 15 * 60
        assertTrue(QuietHoursChecker.isQuietTime(LocalTime.of(13, 30), true, start, end))
        assertFalse(QuietHoursChecker.isQuietTime(LocalTime.of(12, 59), true, start, end))
        assertFalse(QuietHoursChecker.isQuietTime(LocalTime.of(15, 0), true, start, end))
    }
}
