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
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import ru.granit.diary.MainActivity
import ru.granit.diary.core.model.entity.Grade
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

private val SHORT_DATE_FMT = DateTimeFormatter.ofPattern("dd.MM", Locale.forLanguageTag("ru-RU"))

private fun formatShortGradeDate(date: LocalDate): String {
    val today = ru.granit.diary.data.AppClock.today.value
    return when (date) {
        today -> "сег."
        today.minusDays(1) -> "вч."
        else -> date.format(SHORT_DATE_FMT)
    }
}

/**
 * Виджет рабочего стола «Последние оценки» — компактная лента последних полученных
 * оценок, замечаний, пропусков и опозданий.
 */
class AverageGradesWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(120.dp, 110.dp),  // 2×2
            DpSize(250.dp, 70.dp),   // 4×1
            DpSize(250.dp, 120.dp),  // 4×2
            DpSize(250.dp, 200.dp),  // 4×3+
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val cfg = WidgetDataReader.loadInstanceConfig(context, id)
        val snapshot = WidgetDataReader.loadAverageGrades(
            studentIdOverride = cfg.studentId,
            mode = cfg.gradesWidgetMode,
        )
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
        val isWide = LocalSize.current.width >= 220.dp
        val isShort = LocalSize.current.height < 90.dp

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .then(WidgetBackgroundFactory.modifier(context, opacityPercent, darkTheme, 20f))
                .cornerRadius(20.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .clickable(actionStartActivity(launchIntent)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = snapshot.periodTitle.ifBlank { "Последние" },
                    style = TextStyle(
                        color = GlanceTheme.colors.primary,
                        fontSize = (14f * scale).sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                )
                if (snapshot.averageText != "—") {
                    Text(
                        text = snapshot.averageText,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = (13f * scale).sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                }
            }

            Spacer(GlanceModifier.height(6.dp))

            if (snapshot.recentGrades.isEmpty()) {
                Column(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .clickable(actionStartActivity(launchIntent)),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Оценок пока нет",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = (13f * scale).sp,
                        ),
                    )
                }
            } else if (isShort) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    snapshot.recentGrades.take(6).forEachIndexed { idx, grade ->
                        if (idx > 0) Spacer(GlanceModifier.width(6.dp))
                        val (badgeBg, badgeFg) = widgetGradeColors(grade.rawValue, grade.value, scheme, darkTheme)
                        val gradeIntent = Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra(NotificationHelper.EXTRA_OPEN_SUBJECT_ID, grade.subjectId)
                            putExtra(NotificationHelper.EXTRA_OPEN_SUBJECT_NAME, grade.subjectName)
                            snapshot.periodId?.let { putExtra(NotificationHelper.EXTRA_OPEN_PERIOD_ID, it) }
                        }
                        Box(
                            modifier = GlanceModifier
                                .size(30.dp)
                                .cornerRadius(8.dp)
                                .background(ColorProvider(badgeBg))
                                .clickable(actionStartActivity(gradeIntent)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = grade.rawValue,
                                style = TextStyle(
                                    color = ColorProvider(badgeFg),
                                    fontSize = (14f * scale).sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }
            } else {
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(snapshot.recentGrades, itemId = { stableWidgetItemId(it.id) }) { grade ->
                        RecentGradeRow(
                            context = context,
                            grade = grade,
                            periodId = snapshot.periodId,
                            scheme = scheme,
                            darkTheme = darkTheme,
                            scale = scale,
                            showWorkType = isWide,
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun RecentGradeRow(
        context: Context,
        grade: Grade,
        periodId: String?,
        scheme: GradeColorScheme,
        darkTheme: Boolean,
        scale: Float,
        showWorkType: Boolean,
    ) {
        val (badgeBg, badgeFg) = widgetGradeColors(grade.rawValue, grade.value, scheme, darkTheme)
        val gradeIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationHelper.EXTRA_OPEN_SUBJECT_ID, grade.subjectId)
            putExtra(NotificationHelper.EXTRA_OPEN_SUBJECT_NAME, grade.subjectName)
            periodId?.let { putExtra(NotificationHelper.EXTRA_OPEN_PERIOD_ID, it) }
        }
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .padding(vertical = 3.dp)
                .clickable(actionStartActivity(gradeIntent)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = GlanceModifier
                    .size(width = if (grade.rawValue.length > 2) 38.dp else 26.dp, height = 26.dp)
                    .cornerRadius(7.dp)
                    .background(ColorProvider(badgeBg)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = grade.rawValue,
                    style = TextStyle(
                        color = ColorProvider(badgeFg),
                        fontSize = (13f * scale).sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
            Spacer(GlanceModifier.width(8.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = grade.subjectName,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = (14f * scale).sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
                if (showWorkType) {
                    val subtitle = grade.attendanceLabel ?: grade.workType
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = (11f * scale).sp,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(GlanceModifier.width(6.dp))
            Text(
                text = formatShortGradeDate(grade.date),
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = (12f * scale).sp,
                ),
                maxLines = 1,
            )
        }
    }
}

class AverageGradesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AverageGradesWidget()
}
