package ru.granit.diary.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.granit.diary.core.storage.prefs.GradeColorScheme

class GradeColorsContrastTest {

    private fun relativeLuminance(color: Color): Double {
        fun linearize(channel: Float): Double {
            val c = channel.toDouble()
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linearize(color.red) +
            0.7152 * linearize(color.green) +
            0.0722 * linearize(color.blue)
    }

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    @Test
    fun `all grade palette pairs satisfy WCAG AA contrast`() {
        val minRatio = 4.5
        for (scheme in GradeColorScheme.entries) {
            for (darkTheme in listOf(false, true)) {
                val surfaceBg = if (darkTheme) Color(0xFF141518) else Color(0xFFFFFFFF)
                val palette = buildGradePalette(scheme = scheme, darkTheme = darkTheme, harmonizeTarget = null)
                val pairs = listOf(
                    "5" to palette.five,
                    "4" to palette.four,
                    "3" to palette.three,
                    "2" to palette.two,
                    "1" to palette.one,
                    "!" to palette.remark,
                    "н" to palette.absence,
                    "о" to palette.late,
                    "зач" to palette.credit,
                    "незач" to palette.noCredit,
                    "осв" to palette.exempt,
                    "neutral" to palette.neutral,
                )
                for ((label, pair) in pairs) {
                    val effectiveBg = pair.container.compositeOver(surfaceBg)
                    val ratio = contrastRatio(pair.content, effectiveBg)
                    assertTrue(
                        ratio >= minRatio,
                        "Низкий контраст $ratio для $scheme / dark=$darkTheme / '$label' (нужно >= $minRatio)",
                    )
                }
            }
        }
    }
}
