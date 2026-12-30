package ru.granit.diary.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.granit.diary.R
import ru.granit.diary.core.storage.prefs.GradeColorScheme
import ru.granit.diary.core.storage.prefs.ThemeMode
import ru.granit.diary.core.storage.prefs.UserPreferences
import ru.granit.diary.ui.components.AverageBadge
import ru.granit.diary.ui.components.GradeBadge
import ru.granit.diary.ui.theme.LocalGradePalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppearanceSection(
    prefs: UserPreferences,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetGradeColorScheme: (GradeColorScheme) -> Unit,
    onSetColorblindShapes: (Boolean) -> Unit,
    onSetAdvancedMode: (Boolean) -> Unit,
    onToggleHiddenTab: (String) -> Unit,
    onSetLauncherIconPreset: (String) -> Unit,
) {
    val palette = LocalGradePalette.current
    SettingsGroupCard(title = stringResource(R.string.settings_section_appearance)) {
        Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.labelLarge)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            ThemeMode.entries.forEachIndexed { idx, mode ->
                SegmentedButton(
                    selected = prefs.themeMode == mode,
                    onClick = { onSetThemeMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(idx, ThemeMode.entries.size),
                ) {
                    Text(mode.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        SwitchRow(
            title = stringResource(R.string.settings_dynamic_color),
            subtitle = stringResource(R.string.settings_dynamic_color_desc),
            checked = prefs.dynamicColorEnabled,
            onCheckedChange = onSetDynamicColor,
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        Text(stringResource(R.string.settings_grade_scheme), style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GradeColorScheme.entries.forEach { scheme ->
                FilterChip(
                    selected = prefs.gradeColorScheme == scheme,
                    onClick = { onSetGradeColorScheme(scheme) },
                    label = { Text(scheme.label, maxLines = 1) },
                )
            }
        }

        // Локальный предпросмотр выбранной палитры на мини-карточке предмета
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Алгебра (пример)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val rem = palette.remark
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(rem.container)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "!",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = rem.content,
                            )
                        }
                        AverageBadge(average = 4.55, threshold = prefs.roundingThreshold)
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    listOf(
                        "5" to 5,
                        "4" to 4,
                        "3" to 3,
                        "2" to 2,
                        "1" to 1,
                        "!" to null,
                        "н" to null,
                        "о" to null,
                        "зач" to null,
                        "незач" to null,
                        "осв" to null,
                    ).forEach { (label, num) ->
                        GradeBadge(
                            rawValue = label,
                            numericValue = num,
                            size = when {
                                label.length >= 5 -> 48.dp
                                label.length > 2 -> 38.dp
                                else -> 30.dp
                            },
                        )
                    }
                }
            }
        }

        SwitchRow(
            title = "Различимые формы оценок",
            subtitle = "5 — круг, 4 — скруглённый квадрат, 3 — со срезом, 2 — острые углы, 1 — ромб (для дальтоников)",
            checked = prefs.colorblindShapesEnabled,
            onCheckedChange = onSetColorblindShapes,
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        SwitchRow(
            title = stringResource(R.string.settings_advanced_mode),
            subtitle = stringResource(R.string.settings_advanced_mode_desc),
            checked = prefs.advancedModeEnabled,
            onCheckedChange = onSetAdvancedMode,
        )

        if (prefs.advancedModeEnabled) {
            Text("Видимые вкладки (кроме Дневника и Оценок)", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf(
                    "HOMEWORK" to "Домашка",
                    "TEACHERS" to "Учителя",
                    "ANALYTICS" to "Аналитика",
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = key !in prefs.hiddenTabs,
                        onClick = { onToggleHiddenTab(key) },
                        label = { Text(label) },
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        Text("Иконка приложения", style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(
                ru.granit.diary.ui.theme.LauncherIconManager.PRESET_CLASSIC to "Гранит",
                ru.granit.diary.ui.theme.LauncherIconManager.PRESET_LIGHT to "Светлая M3",
                ru.granit.diary.ui.theme.LauncherIconManager.PRESET_GRUVBOX to "Gruvbox",
            ).forEach { (key, label) ->
                FilterChip(
                    selected = prefs.launcherIconPreset == key,
                    onClick = { onSetLauncherIconPreset(key) },
                    label = { Text(label) },
                )
            }
        }
    }
}
