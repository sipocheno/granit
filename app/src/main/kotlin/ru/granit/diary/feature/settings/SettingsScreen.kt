package ru.granit.diary.feature.settings

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.granit.diary.R
import ru.granit.diary.core.storage.prefs.GradeColorScheme
import ru.granit.diary.core.storage.prefs.ThemeMode
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenReLogin: () -> Unit,
    onOpenSwitchStudent: () -> Unit,
    onLoggedOut: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    val snackbarHostState = remember { SnackbarHostState() }
    val cacheClearedText = stringResource(R.string.settings_cache_cleared)

    LaunchedEffect(state.cacheClearedSignal) {
        if (state.cacheClearedSignal) {
            snackbarHostState.showSnackbar(cacheClearedText)
            viewModel.consumeCacheCleared()
        }
    }

    LaunchedEffect(state.loggedOutSignal) {
        if (state.loggedOutSignal) {
            viewModel.consumeLogout()
            onLoggedOut()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Оформление
            item(key = "appearance") {
                SettingsGroupCard(title = stringResource(R.string.settings_section_appearance)) {
                    Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.labelLarge)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ThemeMode.entries.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                selected = prefs.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(idx, ThemeMode.entries.size),
                            ) {
                                Text(mode.label, maxLines = 1)
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SwitchRow(
                        title = stringResource(R.string.settings_dynamic_color),
                        subtitle = stringResource(R.string.settings_dynamic_color_desc),
                        checked = prefs.dynamicColorEnabled,
                        onCheckedChange = viewModel::setDynamicColor,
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
                                onClick = { viewModel.setGradeColorScheme(scheme) },
                                label = { Text(scheme.label, maxLines = 1) },
                            )
                        }
                    }
                    // Живой пример цветов оценок для выбранной схемы
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        listOf("5" to 5, "4" to 4, "3" to 3, "2" to 2, "!" to null, "н" to null, "о" to null).forEach { (label, num) ->
                            ru.granit.diary.ui.components.GradeBadge(
                                rawValue = label,
                                numericValue = num,
                                size = 34.dp,
                            )
                        }
                    }
                }
            }

            // 2. Учёба
            item(key = "study") {
                SettingsGroupCard(title = stringResource(R.string.settings_section_study)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.settings_threshold), style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = DateFormatting.formatAverage(prefs.roundingThreshold),
                            style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(4.50, 4.60, 4.65).forEach { preset ->
                            FilterChip(
                                selected = kotlin.math.abs(prefs.roundingThreshold - preset) < 0.005,
                                onClick = { viewModel.setRoundingThreshold(preset) },
                                label = { Text(DateFormatting.formatAverage(preset)) },
                            )
                        }
                    }
                    Slider(
                        value = prefs.roundingThreshold.toFloat(),
                        onValueChange = { viewModel.setRoundingThreshold((kotlin.math.round(it * 20) / 20.0)) },
                        valueRange = 4.50f..4.85f,
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Text(stringResource(R.string.settings_week_mode), style = MaterialTheme.typography.labelLarge)
                    val selectedWeekLength = when {
                        prefs.showSunday -> 7
                        prefs.weekDays == 6 -> 6
                        else -> 5
                    }
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = selectedWeekLength == 5,
                            onClick = { viewModel.setWeekLength(5) },
                            shape = SegmentedButtonDefaults.itemShape(0, 3),
                        ) { Text(stringResource(R.string.settings_week_5)) }
                        SegmentedButton(
                            selected = selectedWeekLength == 6,
                            onClick = { viewModel.setWeekLength(6) },
                            shape = SegmentedButtonDefaults.itemShape(1, 3),
                        ) { Text(stringResource(R.string.settings_week_6)) }
                        SegmentedButton(
                            selected = selectedWeekLength == 7,
                            onClick = { viewModel.setWeekLength(7) },
                            shape = SegmentedButtonDefaults.itemShape(2, 3),
                        ) { Text(stringResource(R.string.settings_week_7)) }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Text(stringResource(R.string.settings_auto_switch), style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = stringResource(R.string.settings_auto_switch_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15 * 60, 16 * 60, 17 * 60, 18 * 60).forEach { minutes ->
                            FilterChip(
                                selected = prefs.autoSwitchTomorrowMinutes == minutes,
                                onClick = { viewModel.setAutoSwitchMinutes(minutes) },
                                label = { Text(DateFormatting.formatMinutesOfDay(minutes)) },
                            )
                        }
                    }
                }
            }

            // 3. Уведомления
            item(key = "notifications") {
                SettingsGroupCard(title = stringResource(R.string.settings_section_notifications)) {
                    SwitchRow(
                        title = stringResource(R.string.settings_notifications_enabled),
                        subtitle = stringResource(R.string.settings_notifications_desc),
                        checked = prefs.notificationsEnabled,
                        onCheckedChange = viewModel::setNotificationsEnabled,
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Text(stringResource(R.string.settings_sync_interval), style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(30 to "30 мин", 60 to "1 ч", 180 to "3 ч").forEach { (mins, label) ->
                            FilterChip(
                                selected = prefs.syncIntervalMinutes == mins,
                                onClick = { viewModel.setSyncIntervalMinutes(mins) },
                                label = { Text(label) },
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SwitchRow(
                        title = stringResource(R.string.settings_quiet_hours),
                        subtitle = stringResource(
                            R.string.settings_quiet_hours_desc,
                            DateFormatting.formatMinutesOfDay(prefs.quietHoursStartMinutes),
                            DateFormatting.formatMinutesOfDay(prefs.quietHoursEndMinutes),
                        ),
                        checked = prefs.quietHoursEnabled,
                        onCheckedChange = viewModel::setQuietHoursEnabled,
                    )
                }
            }

            // 4. Аккаунт и данные
            item(key = "account") {
                SettingsGroupCard(title = stringResource(R.string.settings_section_account)) {
                    state.activeStudent?.let { student ->
                        Column {
                            Text(
                                text = student.shortName,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Text(
                                text = "${student.className} · ${student.schoolName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    val statusLabel = when {
                        state.isDemoMode -> stringResource(R.string.settings_session_demo)
                        state.sessionExpired -> stringResource(R.string.settings_session_expired)
                        else -> stringResource(R.string.settings_session_active)
                    }
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (state.sessionExpired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    TextButton(onClick = onOpenReLogin, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_refresh_esia), modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = onOpenSwitchStudent, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_switch_student), modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = viewModel::copyDiagnosticReport, modifier = Modifier.fillMaxWidth()) {
                        Text("Скопировать диагностический отчёт", modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = viewModel::clearCache, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_clear_cache), modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = viewModel::logout, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.settings_logout),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                content()
            }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
