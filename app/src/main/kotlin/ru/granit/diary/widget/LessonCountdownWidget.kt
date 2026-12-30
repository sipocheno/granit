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
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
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
 * Компактный 1×1 / 2×1 виджет-счётчик «До конца урока» с полоской прогресса.
 */
class LessonCountdownWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(70.dp, 70.dp),   // 1×1
            DpSize(140.dp, 70.dp),  // 2×1
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val cfg = WidgetDataReader.loadInstanceConfig(context, id)
        val snapshot = WidgetDataReader.loadNextLesson(studentIdOverride = cfg.studentId)
        val progressPercent = WidgetDataReader.computeCurrentLessonProgressPercent()
        val (_, darkTheme) = WidgetDataReader.loadGradePaletteConfig(context)
        val scale = cfg.fontScalePercent / 100f
        provideContent {
            GlanceTheme {
                LessonCountdownContent(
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
    private fun LessonCountdownContent(
        context: Context,
        snapshot: NextLessonSnapshot,
        progressPercent: Int?,
        scale: Float,
        opacityPercent: Int,
        darkTheme: Boolean,
    ) {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .then(WidgetBackgroundFactory.modifier(context, opacityPercent, darkTheme, 18f))
                .cornerRadius(18.dp)
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .clickable(actionStartActivity(launchIntent)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = snapshot.statusText.ifBlank { snapshot.title },
                style = TextStyle(
                    color = GlanceTheme.colors.primary,
                    fontSize = (16f * scale).sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            Spacer(GlanceModifier.height(2.dp))
            Text(
                text = snapshot.title,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = (11f * scale).sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            if (progressPercent != null) {
                Spacer(GlanceModifier.height(4.dp))
                LinearProgressIndicator(
                    progress = (progressPercent / 100f).coerceIn(0f, 1f),
                    modifier = GlanceModifier.fillMaxWidth().height(5.dp).cornerRadius(3.dp),
                    color = GlanceTheme.colors.primary,
                    backgroundColor = GlanceTheme.colors.surfaceVariant,
                )
            }
        }
    }
}

class LessonCountdownWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LessonCountdownWidget()
}
