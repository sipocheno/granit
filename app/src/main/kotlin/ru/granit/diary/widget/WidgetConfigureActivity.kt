package ru.granit.diary.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import ru.granit.diary.R
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import ru.granit.diary.core.storage.prefs.UserPreferences
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.core.storage.prefs.WidgetInstanceConfig
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.ui.theme.GranitTheme
import ru.granit.diary.ui.theme.tabular

/**
 * Экран настройки параметров конкретного экземпляра виджета:
 * прозрачность фона, размер шрифта, скрытие выполненных ДЗ и выбор ученика.
 */
class WidgetConfigureActivity : ComponentActivity() {

    private val preferencesStore: UserPreferencesStore by inject()
    private val repository: DiaryRepository by inject()

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)
        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        enableEdgeToEdge()
        setContent {
            val prefs by preferencesStore.preferencesFlow.collectAsStateWithLifecycle(UserPreferences())
            val students by repository.observeStudents().collectAsStateWithLifecycle(emptyList())
            val existing = prefs.widgetConfigs[appWidgetId.toString()] ?: WidgetInstanceConfig()

            val opacitySlider = rememberSliderState(
                existing.opacityPercent.toFloat().coerceIn(50f, 100f),
                0,
                50f..100f,
            )
            val fontScaleSlider = rememberSliderState(
                existing.fontScalePercent.toFloat().coerceIn(85f, 125f),
                0,
                85f..125f,
            )
            LaunchedEffect(existing.opacityPercent) {
                opacitySlider.value = existing.opacityPercent.toFloat().coerceIn(50f, 100f)
            }
            LaunchedEffect(existing.fontScalePercent) {
                fontScaleSlider.value = existing.fontScalePercent.toFloat().coerceIn(85f, 125f)
            }
            var hideCompleted by remember(appWidgetId, existing.hideCompletedHomework) {
                mutableStateOf(existing.hideCompletedHomework)
            }
            var showDayToggle by remember(appWidgetId, existing.homeworkShowDayToggle) {
                mutableStateOf(existing.homeworkShowDayToggle)
            }
            var gradesMode by remember(appWidgetId, existing.gradesWidgetMode) {
                mutableStateOf(existing.gradesWidgetMode)
            }
            var selectedStudentId by remember(appWidgetId, existing.studentId) {
                mutableStateOf(existing.studentId)
            }

            GranitTheme(
                themeMode = prefs.themeMode,
                dynamicColor = prefs.dynamicColorEnabled,
                gradeColorScheme = prefs.gradeColorScheme,
            ) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("Настройка виджета") },
                            modifier = Modifier.statusBarsPadding(),
                        )
                    },
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("Непрозрачность фона", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${opacitySlider.value.toInt()}%",
                                        style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Slider(
                                    state = opacitySlider,
                                    onValueChange = { opacitySlider.value = it },
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("Размер текста", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${fontScaleSlider.value.toInt()}%",
                                        style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Slider(
                                    state = fontScaleSlider,
                                    onValueChange = { fontScaleSlider.value = it },
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Скрывать выполненные ДЗ", style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            "Для виджета «Домашка»",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = hideCompleted,
                                        onCheckedChange = { hideCompleted = it },
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Кнопка «Сегодня ↔ Завтра»", style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            "Для виджета «Домашка»",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = showDayToggle,
                                        onCheckedChange = { showDayToggle = it },
                                    )
                                }

                                Text("Режим виджета оценок", style = MaterialTheme.typography.titleSmall)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    listOf(
                                        WidgetInstanceConfig.MODE_GRADES_RECENT to "Последние",
                                        WidgetInstanceConfig.MODE_GRADES_AVERAGE to "Средний балл",
                                        WidgetInstanceConfig.MODE_GRADES_PROBLEMS to "Проблемные (≤3, н, !)",
                                    ).forEach { (key, label) ->
                                        FilterChip(
                                            selected = gradesMode == key,
                                            onClick = { gradesMode = key },
                                            label = { Text(label) },
                                        )
                                    }
                                }
                            }
                        }

                        if (students.size > 1) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text("Ученик", style = MaterialTheme.typography.titleSmall)
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        FilterChip(
                                            selected = selectedStudentId == null,
                                            onClick = { selectedStudentId = null },
                                            label = { Text("Активный профиль") },
                                        )
                                        students.forEach { st ->
                                            val suffix = buildString {
                                                if (st.className.isNotBlank()) append(" (${st.className}")
                                                if (st.extras["is_archived"] == "true") {
                                                    append(if (isNotEmpty()) ", архив" else " (архив")
                                                }
                                                if (isNotEmpty()) append(")")
                                            }
                                            FilterChip(
                                                selected = selectedStudentId == st.id,
                                                onClick = { selectedStudentId = st.id },
                                                label = { Text(st.shortName + suffix) },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        Button(
                            onClick = {
                                val cfg = WidgetInstanceConfig(
                                    opacityPercent = opacitySlider.value.toInt().coerceIn(50, 100),
                                    fontScalePercent = fontScaleSlider.value.toInt().coerceIn(85, 125),
                                    hideCompletedHomework = hideCompleted,
                                    studentId = selectedStudentId,
                                    gradesWidgetMode = gradesMode,
                                    homeworkShowDayToggle = showDayToggle,
                                )
                                lifecycleScope.launch {
                                    preferencesStore.setWidgetInstanceConfig(appWidgetId, cfg)
                                    WidgetUpdater.refreshAll(applicationContext)
                                    val resultValue = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                                    setResult(Activity.RESULT_OK, resultValue)
                                    finish()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text(stringResource(R.string.widget_save))
                        }
                    }
                }
            }
        }
    }
}
