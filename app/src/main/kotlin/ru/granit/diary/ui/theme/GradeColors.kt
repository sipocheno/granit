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
    val one: GradeColorPair,
    val remark: GradeColorPair,
    val absence: GradeColorPair,
    val late: GradeColorPair,
    val credit: GradeColorPair,
    val noCredit: GradeColorPair,
    val exempt: GradeColorPair,
    val neutral: GradeColorPair,
) {
    fun forGrade(value: Int?): GradeColorPair = when (value) {
        5 -> five
        4 -> four
        3 -> three
        2 -> two
        1 -> one
        else -> neutral
    }

    fun forRawGrade(rawValue: String, numericValue: Int?): GradeColorPair = when (rawValue.trim().lowercase()) {
        "!" -> remark
        "н", "б", "уп" -> absence
        "о" -> late
        "зач", "зач.", "зачет", "зачёт", "зч" -> credit
        "незач", "незач.", "незачет", "незачёт", "н/з", "нз" -> noCredit
        "осв", "осв.", "освобожден", "освобождён", "освобождена" -> exempt
        else -> forGrade(numericValue)
    }

    fun forAverage(average: Double?, threshold: Double = 4.50): GradeColorPair {
        if (average == null || !average.isFinite()) return neutral
        val offset = ru.granit.diary.core.model.calculator.GradeCalculator.normalizeOffset(threshold)
        return when {
            average >= 4.0 + offset - 1e-9 -> five
            average >= 3.0 + offset - 1e-9 -> four
            average >= 2.0 + offset - 1e-9 -> three
            average >= 1.0 + offset - 1e-9 -> two
            else -> one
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
 * Каждая оценка и отметка разведены по оттенку (WCAG AA >= 4.5:1):
 * - 5 — насыщенный изумрудный, «зач» — бирюзовый (teal)
 * - 4 — синий, «о» — оранжевый, «осв» — дымчато-индиго
 * - 3 — янтарный, «!» — фиолетовый
 * - 2 — тёплый ало-коралловый красный, «1» — глубокий винно-бордовый, «н» — графитово-серый, «незач» — сливовая маджента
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
            val c5 = adjust(Color(0xFF00C853), true)
            val cCredit = adjust(Color(0xFF0D9488), true)
            val c4 = adjust(Color(0xFF2563EB), true)
            val cLate = adjust(Color(0xFFEA580C), true)
            val c3 = adjust(Color(0xFFCA8A04), true)
            val c2 = adjust(Color(0xFFEF4423), true)
            val c1 = adjust(Color(0xFF7A0C2E), true)
            val cRemark = adjust(Color(0xFF9333EA), true)
            val cAbsence = adjust(Color(0xFF475569), false)
            val cNoCredit = adjust(Color(0xFFBE185D), true)
            if (darkTheme) {
                GradePalette(
                    five = GradeColorPair(c5.copy(alpha = 0.28f), Color(0xFF3EF07C)),
                    four = GradeColorPair(c4.copy(alpha = 0.24f), Color(0xFF93C5FD)),
                    three = GradeColorPair(c3.copy(alpha = 0.24f), Color(0xFFFDE047)),
                    two = GradeColorPair(c2.copy(alpha = 0.28f), Color(0xFFFF7B63)),
                    one = GradeColorPair(c1.copy(alpha = 0.68f), Color(0xFFFFE4EA)),
                    remark = GradeColorPair(cRemark.copy(alpha = 0.26f), Color(0xFFD8B4FE)),
                    absence = GradeColorPair(Color(0xFF64748B).copy(alpha = 0.26f), Color(0xFFCBD5E1)),
                    late = GradeColorPair(cLate.copy(alpha = 0.24f), Color(0xFFFDBA74)),
                    credit = GradeColorPair(cCredit.copy(alpha = 0.24f), Color(0xFF5EEAD4)),
                    noCredit = GradeColorPair(cNoCredit.copy(alpha = 0.26f), Color(0xFFF9A8D4)),
                    exempt = GradeColorPair(Color(0xFF302E42), Color(0xFFC4B5FD)),
                    neutral = GradeColorPair(Color(0xFF3A3D42), Color(0xFFD0D4DA)),
                )
            } else {
                // Все пары прошли проверку контрастности WCAG AA (>= 4.5:1)
                GradePalette(
                    five = GradeColorPair(c5.copy(alpha = 0.20f), Color(0xFF006B2B)),
                    four = GradeColorPair(c4.copy(alpha = 0.14f), Color(0xFF1D4ED8)),
                    three = GradeColorPair(c3.copy(alpha = 0.16f), Color(0xFF854D0E)),
                    two = GradeColorPair(c2.copy(alpha = 0.16f), Color(0xFFB5260A)),
                    one = GradeColorPair(c1.copy(alpha = 0.30f), Color(0xFF4E051C)),
                    remark = GradeColorPair(cRemark.copy(alpha = 0.14f), Color(0xFF7E22CE)),
                    absence = GradeColorPair(cAbsence.copy(alpha = 0.14f), Color(0xFF334155)),
                    late = GradeColorPair(cLate.copy(alpha = 0.14f), Color(0xFF9A3412)),
                    credit = GradeColorPair(cCredit.copy(alpha = 0.14f), Color(0xFF0F766E)),
                    noCredit = GradeColorPair(cNoCredit.copy(alpha = 0.14f), Color(0xFF9D174D)),
                    exempt = GradeColorPair(Color(0xFFEAEAF4), Color(0xFF4E467A)),
                    neutral = GradeColorPair(Color(0xFFEAECEF), Color(0xFF4F5660)),
                )
            }
        }

        GradeColorScheme.SOFT -> {
            if (darkTheme) {
                GradePalette(
                    five = GradeColorPair(Color(0xFF243830), Color(0xFF9FD8B4)),
                    four = GradeColorPair(Color(0xFF253347), Color(0xFFA3C4EB)),
                    three = GradeColorPair(Color(0xFF3D3822), Color(0xFFE8D796)),
                    two = GradeColorPair(Color(0xFF422A2D), Color(0xFFF0A8B0)),
                    one = GradeColorPair(Color(0xFF4B2226), Color(0xFFF8C4CA)),
                    remark = GradeColorPair(Color(0xFF342942), Color(0xFFD5B8F2)),
                    absence = GradeColorPair(Color(0xFF2E333B), Color(0xFFC5CCD6)),
                    late = GradeColorPair(Color(0xFF3F2E22), Color(0xFFF2BE94)),
                    credit = GradeColorPair(Color(0xFF1E3836), Color(0xFF8BD8D0)),
                    noCredit = GradeColorPair(Color(0xFF422737), Color(0xFFEFA8CB)),
                    exempt = GradeColorPair(Color(0xFF302E40), Color(0xFFC8C1EB)),
                    neutral = GradeColorPair(Color(0xFF32353B), Color(0xFFC4C9D2)),
                )
            } else {
                // Все пары прошли проверку контрастности WCAG AA (>= 4.5:1)
                GradePalette(
                    five = GradeColorPair(Color(0xFFDDF0E5), Color(0xFF2D5A43)),
                    four = GradeColorPair(Color(0xFFDCE7F7), Color(0xFF2F517C)),
                    three = GradeColorPair(Color(0xFFF6EFD5), Color(0xFF6E561C)),
                    two = GradeColorPair(Color(0xFFF6DFE2), Color(0xFF8A3440)),
                    one = GradeColorPair(Color(0xFFE8C8CC), Color(0xFF601E28)),
                    remark = GradeColorPair(Color(0xFFEDE4F7), Color(0xFF64448C)),
                    absence = GradeColorPair(Color(0xFFE4E7EC), Color(0xFF3F4956)),
                    late = GradeColorPair(Color(0xFFFBE7D8), Color(0xFF8F4A1E)),
                    credit = GradeColorPair(Color(0xFFD4EFEA), Color(0xFF1E5C57)),
                    noCredit = GradeColorPair(Color(0xFFF5DCE8), Color(0xFF87325B)),
                    exempt = GradeColorPair(Color(0xFFE8E7F2), Color(0xFF524B78)),
                    neutral = GradeColorPair(Color(0xFFEDEFF2), Color(0xFF5D646E)),
                )
            }
        }

        GradeColorScheme.CONTRAST -> {
            // Максимальная читаемость: сплошная яркая заливка и белый текст (WCAG AA >= 5.28:1)
            GradePalette(
                five = GradeColorPair(Color(0xFF007D32), Color(0xFFFFFFFF)),
                four = GradeColorPair(Color(0xFF0052C2), Color(0xFFFFFFFF)),
                three = GradeColorPair(Color(0xFF8A5A00), Color(0xFFFFFFFF)),
                two = GradeColorPair(Color(0xFFC92A2A), Color(0xFFFFFFFF)),
                one = GradeColorPair(Color(0xFF6E1418), Color(0xFFFFFFFF)),
                remark = GradeColorPair(Color(0xFF741EC4), Color(0xFFFFFFFF)),
                absence = GradeColorPair(Color(0xFF374151), Color(0xFFFFFFFF)),
                late = GradeColorPair(Color(0xFFB84200), Color(0xFFFFFFFF)),
                credit = GradeColorPair(Color(0xFF0B6E6E), Color(0xFFFFFFFF)),
                noCredit = GradeColorPair(Color(0xFF9D174D), Color(0xFFFFFFFF)),
                exempt = GradeColorPair(Color(0xFF4E467A), Color(0xFFFFFFFF)),
                neutral = GradeColorPair(Color(0xFF4B5563), Color(0xFFFFFFFF)),
            )
        }
    }
}
