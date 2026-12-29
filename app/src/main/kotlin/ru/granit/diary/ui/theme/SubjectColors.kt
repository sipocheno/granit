package ru.granit.diary.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.abs

/**
 * Детерминированная палитра ненавязчивых цветовых меток для предметов.
 */
object SubjectColors {
    private val palette = listOf(
        Color(0xFF2563EB), // синий
        Color(0xFF16A34A), // зелёный
        Color(0xFF9333EA), // фиолетовый
        Color(0xFFEA580C), // оранжевый
        Color(0xFF0891B2), // бирюзовый
        Color(0xFFDB2777), // малиновый
        Color(0xFF4F46E5), // индиго
        Color(0xFF0D9488), // морской
        Color(0xFFCA8A04), // янтарный
        Color(0xFFDC2626), // красный
    )

    fun colorFor(subjectIdOrName: String): Color {
        if (subjectIdOrName.isBlank()) return palette.first()
        val idx = abs(subjectIdOrName.trim().lowercase().hashCode()) % palette.size
        return palette[idx]
    }
}
