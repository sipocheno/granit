package ru.granit.diary.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import ru.granit.diary.MainActivity
import ru.granit.diary.core.storage.prefs.GradeColorScheme
import ru.granit.diary.sync.NotificationHelper
import ru.granit.diary.ui.theme.buildGradePalette

internal fun widgetGradeColors(
    rawValue: String,
    numericValue: Int?,
    scheme: GradeColorScheme = GradeColorScheme.CLASSIC,
    darkTheme: Boolean = false,
): Pair<Color, Color> {
    val palette = buildGradePalette(scheme = scheme, darkTheme = darkTheme, harmonizeTarget = null)
    val pair = palette.forRawGrade(rawValue, numericValue)
    return pair.container to pair.content
}

/**
 * Виджет рабочего стола «Оценки» — общий средний балл и последние оценки.
 */
class AverageGradesWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(120.dp, 110.dp),  // 2×2
            DpSize(250.dp, 70.dp),   // 4×1
            DpSize(250.dp, 120.dp),  // 4×2
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val cfg = WidgetDataReader.loadInstanceConfig(context, id)
        val snapshot = WidgetDataReader.loadAverageGrades(studentIdOverride = cfg.studentId)
        val (scheme, darkTheme) = WidgetDataReader.loadGradePaletteConfig(context)
        val scale = cfg.fontScalePercent / 100f
        provideContent {
            GlanceTheme {
                AverageGradesContent(
                    context = context,
                    snapshot = snapshot,
                    scheme = scheme,
                    darkTheme = darkTheme,
                    scale = scale,
                    opacityPercent = cfg.opacityPercent,
                )
            }
        }
    }

    @Composable
    private fun AverageGradesContent(
        context: Context,
        snapshot: AverageGradesSnapshot,
        scheme: GradeColorScheme,
        darkTheme: Boolean,
        scale: Float,
        opacityPercent: Int,
    ) {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationHelper.EXTRA_OPEN_TAB, NotificationHelper.TAB_GRADES)
        }

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .then(WidgetBackgroundFactory.modifier(context, opacityPercent, darkTheme, 20f))
                .cornerRadius(20.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .clickable(actionStartActivity(launchIntent)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = snapshot.periodTitle,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            Text(
                text = snapshot.averageText,
                style = TextStyle(
                    color = GlanceTheme.colors.primary,
                    fontSize = (26f * scale).sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            if (snapshot.recentGrades.isNotEmpty()) {
                val maxBadges = if (LocalSize.current.width >= 220.dp) 8 else 4
                Spacer(GlanceModifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    snapshot.recentGrades.take(maxBadges).forEachIndexed { idx, grade ->
                        if (idx > 0) Spacer(GlanceModifier.width(4.dp))
                        val (badgeBg, badgeFg) = widgetGradeColors(grade.rawValue, grade.value, scheme, darkTheme)
                        val gradeIntent = Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra(NotificationHelper.EXTRA_OPEN_SUBJECT_ID, grade.subjectId)
                            putExtra(NotificationHelper.EXTRA_OPEN_SUBJECT_NAME, grade.subjectName)
                        }
                        Box(
                            modifier = GlanceModifier
                                .size(22.dp)
                                .cornerRadius(6.dp)
                                .background(ColorProvider(badgeBg))
                                .clickable(actionStartActivity(gradeIntent)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = grade.rawValue,
                                style = TextStyle(
                                    color = ColorProvider(badgeFg),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

class AverageGradesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AverageGradesWidget()
}
