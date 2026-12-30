package ru.granit.diary.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import ru.granit.diary.core.storage.prefs.GradeColorScheme
import ru.granit.diary.core.storage.prefs.ThemeMode

private val GranitLightScheme = lightColorScheme(
    primary = Color(0xFF1F4E79),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD5E5F7),
    onPrimaryContainer = Color(0xFF0A243C),
    secondary = Color(0xFF4E6173),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD5E3F0),
    onSecondaryContainer = Color(0xFF10202F),
    surface = Color(0xFFF7F8FA),
    onSurface = Color(0xFF181C22),
    surfaceVariant = Color(0xFFE6E9EF),
    onSurfaceVariant = Color(0xFF4C5561),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F3F6),
    surfaceContainer = Color(0xFFEBEEF3),
    surfaceContainerHigh = Color(0xFFE4E8EE),
    surfaceContainerHighest = Color(0xFFDDE2E9),
    outline = Color(0xFF747D8A),
    outlineVariant = Color(0xFFC8CFD8),
)

private val GranitDarkScheme = darkColorScheme(
    primary = Color(0xFF9AC7F5),
    onPrimary = Color(0xFF0A2E4F),
    primaryContainer = Color(0xFF163D62),
    onPrimaryContainer = Color(0xFFD6E8FA),
    secondary = Color(0xFFB3C7DA),
    onSecondary = Color(0xFF203242),
    secondaryContainer = Color(0xFF334759),
    onSecondaryContainer = Color(0xFFD7E5F2),
    surface = Color(0xFF111418),
    onSurface = Color(0xFFE2E6EC),
    surfaceVariant = Color(0xFF262B33),
    onSurfaceVariant = Color(0xFFB6BFC9),
    surfaceContainerLowest = Color(0xFF0C0F13),
    surfaceContainerLow = Color(0xFF181C22),
    surfaceContainer = Color(0xFF1E232A),
    surfaceContainerHigh = Color(0xFF252B33),
    surfaceContainerHighest = Color(0xFF2E343D),
    outline = Color(0xFF838D9B),
    outlineVariant = Color(0xFF3D4551),
)

/**
 * Расширение для моноширинных цифр (tnum) — время уроков, даты и средние баллы.
 */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

private val GranitTypography = Typography().let { base ->
    base.copy(
        displaySmall = base.displaySmall.tabular(),
        headlineLarge = base.headlineLarge.tabular(),
        headlineMedium = base.headlineMedium.tabular(),
        titleLarge = base.titleLarge.tabular(),
        labelLarge = base.labelLarge.tabular(),
        labelMedium = base.labelMedium.tabular(),
        labelSmall = base.labelSmall.tabular(),
    )
}

@Composable
fun GranitTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    gradeColorScheme: GradeColorScheme = GradeColorScheme.CLASSIC,
    colorblindShapes: Boolean = false,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val useDynamic = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colorScheme = when {
        useDynamic && darkTheme -> dynamicDarkColorScheme(context)
        useDynamic && !darkTheme -> dynamicLightColorScheme(context)
        darkTheme -> GranitDarkScheme
        else -> GranitLightScheme
    }

    val gradePalette = remember(gradeColorScheme, darkTheme, useDynamic, colorScheme.primary) {
        buildGradePalette(
            scheme = gradeColorScheme,
            darkTheme = darkTheme,
            harmonizeTarget = if (useDynamic) colorScheme.primary else null,
        )
    }

    CompositionLocalProvider(
        LocalGradePalette provides gradePalette,
        LocalColorblindShapes provides colorblindShapes,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = GranitTypography,
            content = content,
        )
    }
}
