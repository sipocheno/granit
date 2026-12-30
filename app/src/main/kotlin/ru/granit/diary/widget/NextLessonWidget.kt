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
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import ru.granit.diary.MainActivity

/**
 * Компактный виджет рабочего стола «Ближайший урок» (Jetpack Glance Material 3).
 */
class NextLessonWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(120.dp, 60.dp),   // 2×1
            DpSize(140.dp, 120.dp),  // 2×2
            DpSize(250.dp, 60.dp),   // 4×1
            DpSize(250.dp, 120.dp),  // 4×2
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val cfg = WidgetDataReader.loadInstanceConfig(context, id)
        val snapshot = WidgetDataReader.loadNextLesson(studentIdOverride = cfg.studentId)
        val progressPercent = if (snapshot.isInProgress) {
            WidgetDataReader.computeCurrentLessonProgressPercent()
        } else {
            null
        }
        val (_, darkTheme) = WidgetDataReader.loadGradePaletteConfig(context)
        val scale = cfg.fontScalePercent / 100f
        provideContent {
            GlanceTheme {
                NextLessonContent(
                    context = context,
                    snapshot = snapshot,
                    progressPercent = progressPercent,
                    scale = scale,
                    opacityPercent = cfg.opacityPercent,
                    darkTheme = darkTheme,
                )
            }
        }
    }

    @Composable
    private fun NextLessonContent(
        context: Context,
        snapshot: NextLessonSnapshot,
        progressPercent: Int?,
        scale: Float,
        opacityPercent: Int,
        darkTheme: Boolean,
    ) {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!snapshot.subjectId.isNullOrBlank() && !snapshot.subjectName.isNullOrBlank()) {
                putExtra(ru.granit.diary.sync.NotificationHelper.EXTRA_OPEN_SUBJECT_ID, snapshot.subjectId)
                putExtra(ru.granit.diary.sync.NotificationHelper.EXTRA_OPEN_SUBJECT_NAME, snapshot.subjectName)
            }
        }

        val isCompactHeight = LocalSize.current.height < 95.dp
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .then(WidgetBackgroundFactory.modifier(context, opacityPercent, darkTheme, 20f))
                .cornerRadius(20.dp)
                .padding(horizontal = 12.dp, vertical = if (isCompactHeight) 6.dp else 10.dp)
                .clickable(actionStartActivity(launchIntent)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (snapshot.statusText.isNotEmpty()) {
                Text(
                    text = snapshot.statusText,
                    style = TextStyle(
                        color = if (snapshot.isInProgress) {
                            GlanceTheme.colors.primary
                        } else {
                            GlanceTheme.colors.onSurfaceVariant
                        },
                        fontSize = (if (isCompactHeight) 11f else 12f * scale).coerceAtMost(13f).sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.fillMaxWidth(),
                )
                Spacer(GlanceModifier.height(if (isCompactHeight) 1.dp else 2.dp))
            }
            Text(
                text = snapshot.title,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = (if (isCompactHeight) 14f else 16f * scale).coerceAtMost(17f).sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = if (isCompactHeight) 1 else 2,
                modifier = GlanceModifier.fillMaxWidth(),
            )
            if (snapshot.subtitle.isNotEmpty()) {
                Spacer(GlanceModifier.height(1.dp))
                Text(
                    text = snapshot.subtitle,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = (if (isCompactHeight) 11f else 12f * scale).coerceAtMost(13f).sp,
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.fillMaxWidth(),
                )
            }
            if (progressPercent != null) {
                Spacer(GlanceModifier.height(if (isCompactHeight) 3.dp else 5.dp))
                LinearProgressIndicator(
                    progress = (progressPercent / 100f).coerceIn(0f, 1f),
                    color = GlanceTheme.colors.primary,
                    backgroundColor = GlanceTheme.colors.surfaceVariant,
                    modifier = GlanceModifier.fillMaxWidth().height(if (isCompactHeight) 3.dp else 4.dp),
                )
            }
        }
    }
}

class NextLessonWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextLessonWidget()
}
