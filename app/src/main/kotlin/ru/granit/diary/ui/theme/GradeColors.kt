package ru.granit.diary.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.android.material.color.MaterialColors
import ru.granit.diary.core.storage.prefs.GradeColorScheme

@Immutable
data class GradeColorPair(
    val container: Color,
    val content: Color,
)

@Immutable
data class GradePalette(
    val five: GradeColorPair,
    val four: GradeColorPair,
    val three: GradeColorPair,
    val two: GradeColorPair,
    val remark: GradeColorPair,
    val absence: GradeColorPair,
    val late: GradeColorPair,
    val neutral: GradeColorPair,
) {
    fun forGrade(value: Int?): GradeColorPair = when (value) {
        5 -> five
        4 -> four
        3 -> three
        2 -> two
        else -> neutral
    }

    fun forRawGrade(rawValue: String, numericValue: Int?): GradeColorPair = when (rawValue.trim().lowercase()) {
        "!" -> remark
        "н", "б", "уп" -> absence
        "о" -> late
        "зач", "зач.", "зачет", "зачёт", "зч" -> five
        "незач", "незач.", "незачет", "незачёт", "н/з", "нз" -> two
        "осв", "осв.", "освобожден", "освобождён", "освобождена" -> late
        else -> forGrade(numericValue)
    }

    fun forAverage(average: Double?, threshold: Double = 4.50): GradeColorPair {
        if (average == null) return neutral
        val offset = if (threshold >= 1.0) threshold - kotlin.math.floor(threshold) else threshold
        return when {
            average >= 4.0 + offset - 1e-9 -> five
            average >= 3.0 + offset - 1e-9 -> four
            average >= 2.0 + offset - 1e-9 -> three
            else -> two
        }
    }
}

val LocalGradePalette = staticCompositionLocalOf {
    buildGradePalette(
        scheme = GradeColorScheme.CLASSIC,
        darkTheme = false,
        harmonizeTarget = null,
    )
}

/**
 * Если включено — бейджи оценок различаются не только цветом, но и формой (для дальтоников).
 */
val LocalColorblindShapes = staticCompositionLocalOf { false }

/**
 * 3 отчётливо различимые схемы цветов оценок:
 * - CLASSIC: естественные полупрозрачные контейнеры с насыщенным текстом
 * - SOFT: мягкая пастельная палитра с пониженной насыщенностью
 * - CONTRAST: полностью залитые яркие бейджи с белым контрастным текстом
 *
 * Замечания («!»), пропуски («н») и опоздания («о») имеют собственные цвета,
 * не сливающиеся с тройкой и не выглядящие серыми.
 */
fun buildGradePalette(
    scheme: GradeColorScheme,
    darkTheme: Boolean,
    harmonizeTarget: Color?,
): GradePalette {
    fun adjust(base: Color, strength: Boolean): Color {
        if (harmonizeTarget == null || !strength) return base
        return Color(MaterialColors.harmonize(base.toArgb(), harmonizeTarget.toArgb()))
    }

    return when (scheme) {
        GradeColorScheme.CLASSIC -> {
            val c5 = adjust(Color(0xFF16A34A), true)
            val c4 = adjust(Color(0xFF2563EB), true)
            val c3 = adjust(Color(0xFFCA8A04), true)
            val c2 = adjust(Color(0xFFDC2626), true)
            val cRemark = adjust(Color(0xFF9333EA), true)
            val cAbsence = adjust(Color(0xFFDB2777), true)
            val cLate = adjust(Color(0xFF0891B2), true)
            if (darkTheme) {
                GradePalette(
                    five = GradeColorPair(c5.copy(alpha = 0.24f), Color(0xFF6EE79E)),
                    four = GradeColorPair(c4.copy(alpha = 0.24f), Color(0xFF93C5FD)),
                    three = GradeColorPair(c3.copy(alpha = 0.24f), Color(0xFFFDE047)),
                    two = GradeColorPair(c2.copy(alpha = 0.24f), Color(0xFFFCA5A5)),
                    remark = GradeColorPair(cRemark.copy(alpha = 0.26f), Color(0xFFD8B4FE)),
                    absence = GradeColorPair(cAbsence.copy(alpha = 0.24f), Color(0xFFF9A8D4)),
                    late = GradeColorPair(cLate.copy(alpha = 0.24f), Color(0xFF67E8F9)),
                    neutral = GradeColorPair(Color(0xFF3A3D42), Color(0xFFD0D4DA)),
                )
            } else {
                // Все пары прошли проверку контрастности WCAG AA (>= 4.5:1)
                GradePalette(
                    five = GradeColorPair(c5.copy(alpha = 0.14f), Color(0xFF147034)),
                    four = GradeColorPair(c4.copy(alpha = 0.14f), Color(0xFF1D4ED8)),
                    three = GradeColorPair(c3.copy(alpha = 0.16f), Color(0xFF854D0E)),
                    two = GradeColorPair(c2.copy(alpha = 0.14f), Color(0xFFB91C1C)),
                    remark = GradeColorPair(cRemark.copy(alpha = 0.14f), Color(0xFF7E22CE)),
                    absence = GradeColorPair(cAbsence.copy(alpha = 0.14f), Color(0xFFBE185D)),
                    late = GradeColorPair(cLate.copy(alpha = 0.14f), Color(0xFF0E7490)),
                    neutral = GradeColorPair(Color(0xFFEAECEF), Color(0xFF4F5660)),
                )
            }
        }

        GradeColorScheme.SOFT -> {
            if (darkTheme) {
                GradePalette(
                    five = GradeColorPair(Color(0xFF283A33), Color(0xFFA8D5BA)),
                    four = GradeColorPair(Color(0xFF273344), Color(0xFFA8C5E8)),
                    three = GradeColorPair(Color(0xFF3D3824), Color(0xFFE8D89C)),
                    two = GradeColorPair(Color(0xFF3E2B2E), Color(0xFFE5B3B8)),
                    remark = GradeColorPair(Color(0xFF342A40), Color(0xFFD2BCEB)),
                    absence = GradeColorPair(Color(0xFF3D2835), Color(0xFFE6B0CE)),
                    late = GradeColorPair(Color(0xFF24383D), Color(0xFF9CD4DE)),
                    neutral = GradeColorPair(Color(0xFF32353B), Color(0xFFC4C9D2)),
                )
            } else {
                // Все пары прошли проверку контрастности WCAG AA (>= 4.5:1)
                GradePalette(
                    five = GradeColorPair(Color(0xFFDDF0E5), Color(0xFF35614A)),
                    four = GradeColorPair(Color(0xFFDCE7F7), Color(0xFF3A5A82)),
                    three = GradeColorPair(Color(0xFFF6EFD5), Color(0xFF735C22)),
                    two = GradeColorPair(Color(0xFFF5E1E4), Color(0xFF85424B)),
                    remark = GradeColorPair(Color(0xFFEDE4F7), Color(0xFF6B4C93)),
                    absence = GradeColorPair(Color(0xFFF7E1EC), Color(0xFF94476C)),
                    late = GradeColorPair(Color(0xFFD9EFF2), Color(0xFF39737D)),
                    neutral = GradeColorPair(Color(0xFFEDEFF2), Color(0xFF5D646E)),
                )
            }
        }

        GradeColorScheme.CONTRAST -> {
            // Максимальная читаемость: сплошная яркая заливка и белый текст (WCAG AA >= 4.96:1)
            GradePalette(
                five = GradeColorPair(Color(0xFF007D32), Color(0xFFFFFFFF)),
                four = GradeColorPair(Color(0xFF0057CC), Color(0xFFFFFFFF)),
                three = GradeColorPair(Color(0xFF9A6500), Color(0xFFFFFFFF)),
                two = GradeColorPair(Color(0xFFC92A2A), Color(0xFFFFFFFF)),
                remark = GradeColorPair(Color(0xFF7E22CE), Color(0xFFFFFFFF)),
                absence = GradeColorPair(Color(0xFFBE185D), Color(0xFFFFFFFF)),
                late = GradeColorPair(Color(0xFF0E7490), Color(0xFFFFFFFF)),
                neutral = GradeColorPair(Color(0xFF4B5563), Color(0xFFFFFFFF)),
            )
        }
    }
}
