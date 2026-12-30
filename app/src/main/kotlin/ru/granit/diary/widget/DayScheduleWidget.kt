package ru.granit.diary.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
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
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import ru.granit.diary.MainActivity
import ru.granit.diary.core.storage.prefs.GradeColorScheme
import ru.granit.diary.data.DateFormatting

/**
 * Большой виджет рабочего стола «День» (Jetpack Glance Material 3).
 * После окончания последнего урока автоматически показывает расписание на завтра.
 */
class DayScheduleWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(140.dp, 120.dp),  // 2×2
            DpSize(250.dp, 120.dp),  // 4×2
            DpSize(250.dp, 220.dp),  // 4×3+
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val cfg = WidgetDataReader.loadInstanceConfig(context, id)
        val snapshot = WidgetDataReader.loadDaySchedule(studentIdOverride = cfg.studentId)
        val (scheme, darkTheme) = WidgetDataReader.loadGradePaletteConfig(context)
        val scale = cfg.fontScalePercent / 100f
        provideContent {
            GlanceTheme {
                DayScheduleContent(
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
    private fun DayScheduleContent(
        context: Context,
        snapshot: DayScheduleSnapshot,
        scheme: GradeColorScheme,
        darkTheme: Boolean,
        scale: Float,
        opacityPercent: Int,
    ) {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .then(WidgetBackgroundFactory.modifier(context, opacityPercent, darkTheme, 22f))
                .cornerRadius(22.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                text = snapshot.headerTitle,
                style = TextStyle(
                    color = GlanceTheme.colors.primary,
                    fontSize = (15f * scale).sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .clickable(actionStartActivity(launchIntent)),
            )
            Spacer(GlanceModifier.height(6.dp))

            if (snapshot.lessons.isEmpty()) {
                Column(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .clickable(actionStartActivity(launchIntent)),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Уроков нет — выходной",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = (14f * scale).sp,
                        ),
                    )
                }
            } else {
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(snapshot.lessons, itemId = { stableWidgetItemId(it.id) }) { lesson ->
                        val lessonIntent = Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra(ru.granit.diary.sync.NotificationHelper.EXTRA_OPEN_SUBJECT_ID, lesson.subjectId)
                            putExtra(ru.granit.diary.sync.NotificationHelper.EXTRA_OPEN_SUBJECT_NAME, lesson.subjectName)
                            snapshot.periodId?.let {
                                putExtra(ru.granit.diary.sync.NotificationHelper.EXTRA_OPEN_PERIOD_ID, it)
                            }
                        }
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clickable(actionStartActivity(lessonIntent)),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = DateFormatting.formatTime(lesson.startTime),
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurfaceVariant,
                                    fontSize = (13f * scale).sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                modifier = GlanceModifier.width(46.dp),
                            )
                            Text(
                                text = if (lesson.isCancelled) "${lesson.subjectName} (отменён)" else lesson.subjectName,
                                style = TextStyle(
                                    color = if (lesson.isCancelled) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface,
                                    fontSize = (14f * scale).sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 2,
                                modifier = GlanceModifier.defaultWeight(),
                            )
                            lesson.room?.let { room ->
                                Spacer(GlanceModifier.width(4.dp))
                                Text(
                                    text = room,
                                    style = TextStyle(
                                        color = GlanceTheme.colors.onSurfaceVariant,
                                        fontSize = (12f * scale).sp,
                                    ),
                                    maxLines = 1,
                                )
                            }
                            if (lesson.grades.isNotEmpty()) {
                                Spacer(GlanceModifier.width(6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    lesson.grades.take(3).forEachIndexed { idx, grade ->
                                        if (idx > 0) Spacer(GlanceModifier.width(4.dp))
                                        Text(
                                            text = grade.rawValue,
                                            style = TextStyle(
                                                color = ColorProvider(widgetGradeColors(grade.rawValue, grade.value, scheme, darkTheme).second),
                                                fontSize = (14f * scale).sp,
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
        }
    }
}

class DayScheduleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DayScheduleWidget()
}
