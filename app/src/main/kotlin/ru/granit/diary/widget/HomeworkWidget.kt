package ru.granit.diary.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import ru.granit.diary.MainActivity
import ru.granit.diary.core.model.entity.Homework
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.data.homeworkKind
import ru.granit.diary.sync.NotificationHelper

private val HW_ID_KEY = ActionParameters.Key<String>("homework_id")
private val HW_KIND_KEY = ActionParameters.Key<String>("homework_kind")
private val HW_DONE_KEY = ActionParameters.Key<Boolean>("homework_done")
private val HW_DAY_OFFSET_PREF = intPreferencesKey("hw_day_offset")

/**
 * Виджет «Домашка» с мгновенным переключением дня (Сегодня ↔ Завтра) через
 * Glance PreferencesState, вертикальной прокруткой всех заданий и отметкой выполнения.
 */
class HomeworkWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(140.dp, 120.dp),  // 2×2
            DpSize(250.dp, 120.dp),  // 4×2
            DpSize(250.dp, 220.dp),  // 4×3+
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val cfg = WidgetDataReader.loadInstanceConfig(context, id)
        val snapshotBase = WidgetDataReader.loadTomorrowHomework(
            studentIdOverride = cfg.studentId,
            hideCompletedOverride = cfg.hideCompletedHomework,
            dayOffset = 0,
        )
        val snapshotNext = WidgetDataReader.loadTomorrowHomework(
            studentIdOverride = cfg.studentId,
            hideCompletedOverride = cfg.hideCompletedHomework,
            dayOffset = 1,
        )
        val (_, darkTheme) = WidgetDataReader.loadGradePaletteConfig(context)
        val scale = cfg.fontScalePercent / 100f
        provideContent {
            val prefs = currentState<Preferences>()
            val offset = (prefs[HW_DAY_OFFSET_PREF] ?: 0).coerceIn(0, 1)
            val snapshot = if (offset == 0) snapshotBase else snapshotNext
            GlanceTheme {
                HomeworkWidgetContent(
                    context = context,
                    snapshot = snapshot,
                    scale = scale,
                    opacityPercent = cfg.opacityPercent,
                    darkTheme = darkTheme,
                    showDayToggle = cfg.homeworkShowDayToggle,
                )
            }
        }
    }

    @Composable
    private fun HomeworkWidgetContent(
        context: Context,
        snapshot: HomeworkWidgetSnapshot,
        scale: Float,
        opacityPercent: Int,
        darkTheme: Boolean,
        showDayToggle: Boolean,
    ) {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationHelper.EXTRA_OPEN_TAB, NotificationHelper.TAB_HOMEWORK)
        }

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .then(WidgetBackgroundFactory.modifier(context, opacityPercent, darkTheme, 20f))
                .cornerRadius(20.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .clickable(actionStartActivity(launchIntent)),
                ) {
                    Text(
                        text = snapshot.headerTitle,
                        style = TextStyle(
                            color = GlanceTheme.colors.primary,
                            fontSize = (15f * scale).sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    if (snapshot.items.isNotEmpty()) {
                        val undone = snapshot.items.count { !it.isCompleted }
                        Text(
                            text = if (undone == 0) "Всё сделано ✓" else "Осталось: $undone",
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = (12f * scale).sp,
                            ),
                            maxLines = 1,
                        )
                    }
                }
                if (showDayToggle) {
                    Spacer(GlanceModifier.width(6.dp))
                    Box(
                        modifier = GlanceModifier
                            .background(GlanceTheme.colors.surfaceVariant)
                            .cornerRadius(10.dp)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .clickable(actionRunCallback<SwitchHomeworkDayAction>()),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = snapshot.toggleLabel,
                            style = TextStyle(
                                color = GlanceTheme.colors.primary,
                                fontSize = (12f * scale).sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(GlanceModifier.height(6.dp))

            if (snapshot.items.isEmpty()) {
                Column(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .clickable(actionStartActivity(launchIntent)),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Домашних заданий нет",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = (14f * scale).sp,
                        ),
                    )
                }
            } else {
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(snapshot.items, itemId = { stableWidgetItemId(it.homeworkKind + ":" + it.id) }) { hw ->
                        Column {
                            HomeworkWidgetRow(hw = hw, scale = scale)
                            Spacer(GlanceModifier.height(5.dp))
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun HomeworkWidgetRow(hw: Homework, scale: Float) {
        val nextState = !hw.isCompleted
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(GlanceTheme.colors.surfaceVariant)
                .cornerRadius(12.dp)
                .padding(horizontal = 10.dp, vertical = 7.dp)
                .clickable(
                    actionRunCallback<ToggleHomeworkAction>(
                        actionParametersOf(
                            HW_ID_KEY to hw.id,
                            HW_KIND_KEY to hw.homeworkKind,
                            HW_DONE_KEY to nextState,
                        ),
                    ),
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (hw.isCompleted) "☑" else "☐",
                style = TextStyle(
                    color = if (hw.isCompleted) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant,
                    fontSize = (18f * scale).sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(GlanceModifier.width(8.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = hw.subjectName,
                    style = TextStyle(
                        color = if (hw.isCompleted) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface,
                        fontSize = (14f * scale).sp,
                        fontWeight = FontWeight.Bold,
                        textDecoration = if (hw.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = hw.text.replace("\n", " "),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = (13f * scale).sp,
                        textDecoration = if (hw.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                    ),
                    maxLines = 2,
                )
            }
        }
    }
}

class SwitchHomeworkDayAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
            val current = prefs[HW_DAY_OFFSET_PREF] ?: 0
            prefs.toMutablePreferences().apply {
                this[HW_DAY_OFFSET_PREF] = if (current == 0) 1 else 0
            }
        }
        HomeworkWidget().update(context, glanceId)
    }
}

class ToggleHomeworkAction : ActionCallback, KoinComponent {
    private val repository: DiaryRepository by inject()

    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val hwId = parameters[HW_ID_KEY] ?: return
        val done = parameters[HW_DONE_KEY] ?: return
        val kind = parameters[HW_KIND_KEY] ?: return
        val cfg = WidgetDataReader.loadInstanceConfig(context, glanceId)
        val studentId = repository.activeWidgetStudentId(cfg.studentId) ?: return
        repository.toggleHomeworkCompleted(hwId, done, kind, studentId)
        HomeworkWidget().update(context, glanceId)
        WidgetUpdater.refreshAll(context)
    }
}

class HomeworkWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HomeworkWidget()
}
