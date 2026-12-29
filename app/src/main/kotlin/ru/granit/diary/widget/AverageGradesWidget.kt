package ru.granit.diary.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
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
import ru.granit.diary.sync.NotificationHelper

internal fun widgetGradeColor(rawValue: String, numericValue: Int?): Color =
    when (rawValue.trim().lowercase()) {
        "5" -> Color(0xFF22C55E)
        "4" -> Color(0xFF3B82F6)
        "3" -> Color(0xFFEAB308)
        "2" -> Color(0xFFEF4444)
        "!" -> Color(0xFFA855F7)
        "н", "б", "уп" -> Color(0xFFEC4899)
        "о" -> Color(0xFF06B6D4)
        else -> when (numericValue) {
            5 -> Color(0xFF22C55E)
            4 -> Color(0xFF3B82F6)
            3 -> Color(0xFFEAB308)
            2 -> Color(0xFFEF4444)
            else -> Color(0xFF94A3B8)
        }
    }

/**
 * Виджет рабочего стола «Оценки» — общий средний балл и последние оценки.
 */
class AverageGradesWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetDataReader.loadAverageGrades()
        provideContent {
            GlanceTheme {
                AverageGradesContent(context = context, snapshot = snapshot)
            }
        }
    }

    @Composable
    private fun AverageGradesContent(
        context: Context,
        snapshot: AverageGradesSnapshot,
    ) {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationHelper.EXTRA_OPEN_TAB, NotificationHelper.TAB_GRADES)
        }

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.widgetBackground)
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
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            if (snapshot.recentGrades.isNotEmpty()) {
                Spacer(GlanceModifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    snapshot.recentGrades.forEachIndexed { idx, grade ->
                        if (idx > 0) Spacer(GlanceModifier.width(4.dp))
                        val badgeColor = widgetGradeColor(grade.rawValue, grade.value)
                        Box(
                            modifier = GlanceModifier
                                .size(22.dp)
                                .cornerRadius(6.dp)
                                .background(ColorProvider(badgeColor)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = grade.rawValue,
                                style = TextStyle(
                                    color = ColorProvider(Color.White),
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
