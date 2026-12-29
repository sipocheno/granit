package ru.granit.diary.feature.settings

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.rememberDatePickerState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.input.PasswordVisualTransformation
import ru.granit.diary.data.ScheduleImageOrientation
import ru.granit.diary.data.WallpaperOptions
import ru.granit.diary.data.WallpaperTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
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
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.granit.diary.R
import ru.granit.diary.core.model.calculator.WorkTypeWeights
import ru.granit.diary.core.model.entity.BellPresets
import ru.granit.diary.core.storage.prefs.GradeColorScheme
import ru.granit.diary.core.storage.prefs.ThemeMode
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.ui.components.GradeBadge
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
    var weightsExpanded by remember { mutableStateOf(false) }
    var bellsExpanded by remember { mutableStateOf(false) }
    var editingQuietStart by remember { mutableStateOf(false) }
    var editingQuietEnd by remember { mutableStateOf(false) }
    var selectedSection by remember { mutableStateOf("all") }
    var showWallpaperDialog by remember { mutableStateOf(false) }
    var showBellDatePicker by remember { mutableStateOf(false) }
    var pendingBellDate by remember { mutableStateOf<LocalDate?>(null) }
    var subjectSoundsExpanded by remember { mutableStateOf(false) }
    var ringtoneTargetSubjectId by remember { mutableStateOf<String?>(null) }
    var showExportSessionDialog by remember { mutableStateOf(false) }
    var pendingImportSessionUri by remember { mutableStateOf<Uri?>(null) }
    var showCustomThresholdDialog by remember { mutableStateOf(false) }
    val primaryArgb = MaterialTheme.colorScheme.primary.toArgb()

    val ringtoneLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        val subjectId = ringtoneTargetSubjectId
        ringtoneTargetSubjectId = null
        if (subjectId != null && res.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            viewModel.setSubjectNotificationSound(subjectId, uri?.toString())
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importBackupFromUri(uri)
        }
    }

    val importBackupZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importBackupZipFromUri(uri)
        }
    }

    val importSchoolConfigLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importSchoolConfigFromUri(uri)
        }
    }

    val importSessionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            pendingImportSessionUri = uri
        }
    }

    LaunchedEffect(state.cacheClearedSignal) {
        if (state.cacheClearedSignal) {
            snackbarHostState.showSnackbar(cacheClearedText)
            viewModel.consumeCacheCleared()
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        val isBellRemoval = msg.startsWith("Удалён профиль на") && viewModel.consumeRemovedBellProfileUndo()
        val result = snackbarHostState.showSnackbar(
            message = msg,
            actionLabel = if (isBellRemoval) "Отменить" else null,
        )
        if (result == androidx.compose.material3.SnackbarResult.ActionPerformed && isBellRemoval) {
            viewModel.undoRemoveBellProfileDate()
        }
        viewModel.consumeStatusMessage()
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
            item(key = "section_filter") {
                val tabs = listOf(
                    "all" to "Все",
                    "appearance" to "Вид",
                    "weights" to "Веса",
                    "bells" to "Звонки",
                    "notify" to "Уведомления",
                    "export" to "Экспорт",
                    "account" to "Аккаунт",
                    "updates" to "Обновления",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    tabs.forEach { (key, label) ->
                        FilterChip(
                            selected = selectedSection == key,
                            onClick = { selectedSection = key },
                            label = { Text(label, maxLines = 1) },
                        )
                    }
                }
            }

            // 1. Оформление
            if (selectedSection == "all" || selectedSection == "appearance") item(key = "appearance") {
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
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        listOf("5" to 5, "4" to 4, "3" to 3, "2" to 2, "!" to null, "н" to null, "о" to null, "зач" to null, "осв" to null).forEach { (label, num) ->
                            GradeBadge(
                                rawValue = label,
                                numericValue = num,
                                size = if (label.length > 2) 38.dp else 32.dp,
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SwitchRow(
                        title = stringResource(R.string.settings_advanced_mode),
                        subtitle = stringResource(R.string.settings_advanced_mode_desc),
                        checked = prefs.advancedModeEnabled,
                        onCheckedChange = viewModel::setAdvancedMode,
                    )
                }
            }

            // 2. Коэффициенты по типам работ (ПРИОРИТЕТНАЯ ЗАДАЧА №1)
            if (selectedSection == "all" || selectedSection == "weights") item(key = "work_type_weights") {
                SettingsGroupCard(title = stringResource(R.string.settings_section_weights)) {
                    Text(
                        text = stringResource(R.string.settings_weights_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val previewList = if (weightsExpanded) state.workTypes else state.workTypes.take(5)
                    previewList.forEach { typeName ->
                        val normKey = WorkTypeWeights.normalize(typeName)
                        val selectedWeight = prefs.workTypeWeights[normKey] ?: 1.0
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = typeName,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = WorkTypeWeights.formatWeight(selectedWeight),
                                    style = MaterialTheme.typography.labelLarge.tabular().copy(fontWeight = FontWeight.Bold),
                                    color = if (normKey in prefs.workTypeWeights) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                WorkTypeWeights.PRESET_WEIGHTS.forEach { preset ->
                                    FilterChip(
                                        selected = kotlin.math.abs(selectedWeight - preset) < 0.01,
                                        onClick = { viewModel.setWorkTypeWeight(typeName, preset) },
                                        label = {
                                            Text(
                                                text = WorkTypeWeights.formatWeight(preset),
                                                style = MaterialTheme.typography.labelMedium.tabular(),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                        if (typeName != previewList.last()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (state.workTypes.size > 5) {
                            TextButton(onClick = { weightsExpanded = !weightsExpanded }) {
                                Icon(
                                    imageVector = if (weightsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                )
                                Text(if (weightsExpanded) "Свернуть" else "Показать все (${state.workTypes.size})")
                            }
                        }
                        if (prefs.workTypeWeights.isNotEmpty()) {
                            TextButton(onClick = viewModel::resetWorkTypeWeights) {
                                Text(stringResource(R.string.settings_weights_reset))
                            }
                        }
                    }
                }
            }

            // 3. Учёба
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
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(4.50, 4.60, 4.65).forEach { preset ->
                            FilterChip(
                                selected = kotlin.math.abs(prefs.roundingThreshold - preset) < 0.005,
                                onClick = { viewModel.setRoundingThreshold(preset) },
                                label = { Text(DateFormatting.formatAverage(preset)) },
                            )
                        }
                        FilterChip(
                            selected = listOf(4.50, 4.60, 4.65).none { kotlin.math.abs(prefs.roundingThreshold - it) < 0.005 },
                            onClick = { showCustomThresholdDialog = true },
                            label = { Text("Другой…") },
                        )
                    }
                    val sliderState = rememberSliderState(
                        prefs.roundingThreshold.toFloat(),
                        0,
                        4.50f..4.85f,
                    )
                    LaunchedEffect(prefs.roundingThreshold, sliderState.isDragging) {
                        if (!sliderState.isDragging) {
                            val target = prefs.roundingThreshold.toFloat()
                            if (kotlin.math.abs(sliderState.value - target) > 0.005f) {
                                sliderState.value = target
                            }
                        }
                    }
                    Slider(
                        state = sliderState,
                        onValueChange = { raw ->
                            val snapped = (kotlin.math.round(raw * 20f) / 20f).coerceIn(4.50f, 4.85f)
                            sliderState.value = snapped
                        },
                        onValueChangeFinished = {
                            val snapped = (kotlin.math.round(sliderState.value * 20) / 20.0).coerceIn(4.50, 4.85)
                            viewModel.setRoundingThreshold(snapped)
                        },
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
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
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

            // 4. Расписание звонков (в расширенном режиме или если уже включено)
            if ((prefs.advancedModeEnabled || prefs.customBellsEnabled || selectedSection == "bells") && (selectedSection == "all" || selectedSection == "bells")) {
                item(key = "bells") {
                    SettingsGroupCard(title = stringResource(R.string.settings_section_bells)) {
                        Text(
                            text = "Профиль звонков на сегодня",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FilterChip(
                                selected = false,
                                onClick = { viewModel.setBellProfileForToday(null) },
                                label = { Text("Сбросить") },
                            )
                            prefs.bellProfiles.forEach { profile ->
                                FilterChip(
                                    selected = false,
                                    onClick = { viewModel.setBellProfileForToday(profile.id) },
                                    label = { Text(profile.name) },
                                )
                            }
                        }
                        Text(
                            text = "Профиль для субботы",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FilterChip(
                                selected = prefs.saturdayProfileId == null,
                                onClick = { viewModel.setSaturdayProfileId(null) },
                                label = { Text("Обычный") },
                            )
                            prefs.bellProfiles.forEach { profile ->
                                FilterChip(
                                    selected = prefs.saturdayProfileId == profile.id,
                                    onClick = { viewModel.setSaturdayProfileId(profile.id) },
                                    label = { Text(profile.name) },
                                )
                            }
                        }
                        TextButton(
                            onClick = { showBellDatePicker = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.DateRange, contentDescription = null)
                            Text("  Назначить профиль на дату из календаря…", modifier = Modifier.weight(1f))
                        }
                        if (state.bellProfileDates.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                state.bellProfileDates.forEach { (epochDay, profileId) ->
                                    val date = LocalDate.ofEpochDay(epochDay)
                                    val profileName = prefs.bellProfiles.firstOrNull { it.id == profileId }?.name ?: profileId
                                    FilterChip(
                                        selected = true,
                                        onClick = { viewModel.setBellProfileForDate(date, null) },
                                        label = { Text("${DateFormatting.dayMonthShort(date)}: $profileName") },
                                        trailingIcon = {
                                            Icon(Icons.Rounded.Close, contentDescription = "Удалить дату", modifier = Modifier.padding(start = 2.dp).size(14.dp))
                                        },
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        SwitchRow(
                            title = stringResource(R.string.settings_custom_bells),
                            subtitle = stringResource(R.string.settings_custom_bells_desc),
                            checked = prefs.customBellsEnabled,
                            onCheckedChange = viewModel::setCustomBellsEnabled,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FilterChip(
                                selected = prefs.customBellsEnabled && prefs.customBells == BellPresets.STANDARD,
                                onClick = { viewModel.applyBellPreset(BellPresets.STANDARD) },
                                label = { Text("Обычные (45 мин)") },
                            )
                            FilterChip(
                                selected = prefs.customBellsEnabled && prefs.customBells == BellPresets.SHORTENED,
                                onClick = { viewModel.applyBellPreset(BellPresets.SHORTENED) },
                                label = { Text("Сокращённые (35 мин)") },
                            )
                            FilterChip(
                                selected = prefs.customBellsEnabled && prefs.customBells == BellPresets.SECOND_SHIFT,
                                onClick = { viewModel.applyBellPreset(BellPresets.SECOND_SHIFT) },
                                label = { Text("Вторая смена") },
                            )
                        }
                        if (prefs.customBellsEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Длительность урока", style = MaterialTheme.typography.bodyMedium)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { viewModel.setBellDurations(prefs.customBellDurationMinutes - 5, prefs.customBreakDurationMinutes) }) {
                                        Icon(Icons.Rounded.Remove, contentDescription = "Короче на 5 мин")
                                    }
                                    Text("${prefs.customBellDurationMinutes} мин", style = MaterialTheme.typography.labelLarge.tabular().copy(fontWeight = FontWeight.SemiBold))
                                    IconButton(onClick = { viewModel.setBellDurations(prefs.customBellDurationMinutes + 5, prefs.customBreakDurationMinutes) }) {
                                        Icon(Icons.Rounded.Add, contentDescription = "Длиннее на 5 мин")
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Перемена", style = MaterialTheme.typography.bodyMedium)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { viewModel.setBellDurations(prefs.customBellDurationMinutes, prefs.customBreakDurationMinutes - 5) }) {
                                        Icon(Icons.Rounded.Remove, contentDescription = "Короче на 5 мин")
                                    }
                                    Text("${prefs.customBreakDurationMinutes} мин", style = MaterialTheme.typography.labelLarge.tabular().copy(fontWeight = FontWeight.SemiBold))
                                    IconButton(onClick = { viewModel.setBellDurations(prefs.customBellDurationMinutes, prefs.customBreakDurationMinutes + 5) }) {
                                        Icon(Icons.Rounded.Add, contentDescription = "Длиннее на 5 мин")
                                    }
                                }
                            }
                            TextButton(onClick = { bellsExpanded = !bellsExpanded }) {
                                Icon(
                                    imageVector = if (bellsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                )
                                Text(if (bellsExpanded) "Скрыть уроки" else "Настроить каждый урок")
                            }
                            if (bellsExpanded) {
                                prefs.customBells.forEach { slot ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "${slot.number} урок",
                                            style = MaterialTheme.typography.bodyMedium.tabular(),
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(onClick = { viewModel.shiftBellSlot(slot.number, -5) }) {
                                                Icon(Icons.Rounded.Remove, contentDescription = "Раньше на 5 мин")
                                            }
                                            Text(
                                                text = "${DateFormatting.formatMinutesOfDay(slot.startMinutes)}–${DateFormatting.formatMinutesOfDay(slot.endMinutes)}",
                                                style = MaterialTheme.typography.labelLarge.tabular().copy(fontWeight = FontWeight.SemiBold),
                                            )
                                            IconButton(onClick = { viewModel.shiftBellSlot(slot.number, 5) }) {
                                                Icon(Icons.Rounded.Add, contentDescription = "Позже на 5 мин")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Уведомления
            if (selectedSection == "all" || selectedSection == "notify") item(key = "notifications") {
                SettingsGroupCard(title = stringResource(R.string.settings_section_notifications)) {
                    SwitchRow(
                        title = stringResource(R.string.settings_notifications_enabled),
                        subtitle = stringResource(R.string.settings_notifications_desc),
                        checked = prefs.notificationsEnabled,
                        onCheckedChange = viewModel::setNotificationsEnabled,
                    )

                    if (prefs.notificationsEnabled) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FilterChip(
                                selected = prefs.notifyNewGrades,
                                onClick = { viewModel.setNotifyNewGrades(!prefs.notifyNewGrades) },
                                label = { Text(stringResource(R.string.settings_notify_grades)) },
                            )
                            FilterChip(
                                selected = prefs.notifyRemarks,
                                onClick = { viewModel.setNotifyRemarks(!prefs.notifyRemarks) },
                                label = { Text(stringResource(R.string.settings_notify_remarks)) },
                            )
                            FilterChip(
                                selected = prefs.notifyNewHomework,
                                onClick = { viewModel.setNotifyNewHomework(!prefs.notifyNewHomework) },
                                label = { Text(stringResource(R.string.settings_notify_homework)) },
                            )
                            FilterChip(
                                selected = prefs.notifyScheduleChanges,
                                onClick = { viewModel.setNotifyScheduleChanges(!prefs.notifyScheduleChanges) },
                                label = { Text(stringResource(R.string.settings_notify_schedule)) },
                            )
                        }
                        if (prefs.notifyNewGrades) {
                            Text("Порог уведомлений об оценках", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                listOf(null to "Все", 4 to "≤ 4", 3 to "≤ 3", 2 to "Только 2").forEach { (limit, label) ->
                                    FilterChip(
                                        selected = prefs.notifyGradeMaxValue == limit,
                                        onClick = { viewModel.setNotifyGradeMaxValue(limit) },
                                        label = { Text(label) },
                                    )
                                }
                            }
                        }
                        if (prefs.notifyNewGrades && state.subjects.isNotEmpty()) {
                            TextButton(
                                onClick = { subjectSoundsExpanded = !subjectSoundsExpanded },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.NotificationsActive, contentDescription = null)
                                Text(
                                    text = if (subjectSoundsExpanded) "  Скрыть звуки по предметам" else "  Приоритет и звуки по предметам",
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (subjectSoundsExpanded) {
                                state.subjects.forEach { subj ->
                                    val isPriority = subj.id in prefs.prioritySubjects
                                    val hasCustomSound = !prefs.subjectNotificationSounds[subj.id].isNullOrBlank()
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = subj.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(onClick = { viewModel.togglePrioritySubject(subj.id) }) {
                                            Icon(
                                                imageVector = if (isPriority) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                                contentDescription = if (isPriority) "Убрать приоритет" else "Сделать приоритетным",
                                                tint = if (isPriority) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        FilterChip(
                                            selected = hasCustomSound,
                                            onClick = {
                                                ringtoneTargetSubjectId = subj.id
                                                val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                                    putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                                                    putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Звук: ${subj.name}")
                                                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                                                }
                                                try {
                                                    ringtoneLauncher.launch(intent)
                                                } catch (_: Exception) {
                                                    ringtoneTargetSubjectId = null
                                                }
                                            },
                                            label = { Text(if (hasCustomSound) "Свой звук" else "Звук") },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    TextButton(
                        onClick = viewModel::sendTestNotification,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Отправить тестовое уведомление", modifier = Modifier.fillMaxWidth())
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Надёжная работа в фоне",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        val manufacturer = Build.MANUFACTURER.lowercase()
                        val oemHint = when {
                            "xiaomi" in manufacturer || "redmi" in manufacturer || "poco" in manufacturer ->
                                "На Xiaomi/HyperOS откройте «Экономия заряда» → «Нет ограничений» и включите «Автозапуск», чтобы уведомления и будильники не отключались."
                            "samsung" in manufacturer ->
                                "На Samsung добавьте «Гранит» в «Неспящие приложения» и выберите «Без ограничений» в разделе Батарея."
                            "huawei" in manufacturer || "honor" in manufacturer ->
                                "На Huawei/Honor отключите автоматическое управление запуском для «Гранита» в разделе Батарея."
                            "realme" in manufacturer || "oppo" in manufacturer || "oneplus" in manufacturer || "vivo" in manufacturer ->
                                "Разрешите фоновую активность и автозапуск для «Гранита» в настройках батареи."
                            else ->
                                "Если уведомления приходят с задержкой, выберите «Без ограничений» для расхода батареи в настройках системы."
                        }
                        Text(
                            text = oemHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(
                            onClick = viewModel::openBatteryOptimizationSettings,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Открыть настройки приложения и батареи", modifier = Modifier.fillMaxWidth())
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SwitchRow(
                        title = stringResource(R.string.settings_live_timer),
                        subtitle = stringResource(R.string.settings_live_timer_desc),
                        checked = prefs.liveLessonTimerEnabled,
                        onCheckedChange = viewModel::setLiveLessonTimer,
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SwitchRow(
                        title = "Виджет ДЗ: только невыполненные",
                        subtitle = "Скрывать отмеченные задания в виджете «Домашка»",
                        checked = prefs.widgetShowOnlyUndoneHomework,
                        onCheckedChange = viewModel::setWidgetShowOnlyUndoneHomework,
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SwitchRow(
                        title = "Утренний брифинг",
                        subtitle = "За ${prefs.morningBriefingMinutesBefore} мин до первого урока: расписание и заметки",
                        checked = prefs.morningBriefingEnabled,
                        onCheckedChange = { viewModel.setMorningBriefing(it) },
                    )
                    if (prefs.morningBriefingEnabled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(30, 45, 60).forEach { mins ->
                                FilterChip(
                                    selected = prefs.morningBriefingMinutesBefore == mins,
                                    onClick = { viewModel.setMorningBriefing(true, mins) },
                                    label = { Text("За $mins мин") },
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SwitchRow(
                        title = stringResource(R.string.settings_evening_digest),
                        subtitle = stringResource(R.string.settings_evening_digest_desc),
                        checked = prefs.eveningDigestEnabled,
                        onCheckedChange = { viewModel.setEveningDigest(it) },
                    )
                    if (prefs.eveningDigestEnabled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(18 * 60, 19 * 60, 20 * 60).forEach { mins ->
                                FilterChip(
                                    selected = prefs.eveningDigestMinutes == mins,
                                    onClick = { viewModel.setEveningDigest(true, mins) },
                                    label = { Text(DateFormatting.formatMinutesOfDay(mins)) },
                                )
                            }
                        }
                    }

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
                    if (prefs.quietHoursEnabled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = false,
                                onClick = { editingQuietStart = true },
                                label = { Text("С ${DateFormatting.formatMinutesOfDay(prefs.quietHoursStartMinutes)}") },
                            )
                            FilterChip(
                                selected = false,
                                onClick = { editingQuietEnd = true },
                                label = { Text("До ${DateFormatting.formatMinutesOfDay(prefs.quietHoursEndMinutes)}") },
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    SwitchRow(
                        title = "Не беспокоить во время урока",
                        subtitle = "Откладывать уведомления об оценках и ДЗ, пока идёт урок по расписанию",
                        checked = prefs.quietDuringLessonsEnabled,
                        onCheckedChange = viewModel::setQuietDuringLessons,
                    )
                }
            }

            // 6. Экспорт и бэкап
            if (selectedSection == "all" || selectedSection == "export") item(key = "export") {
                SettingsGroupCard(title = stringResource(R.string.settings_section_export)) {
                    ExportActionRow(
                        label = stringResource(R.string.settings_export_pdf),
                        loading = state.exportingKey == "pdf",
                        onClick = viewModel::exportGradesPdf,
                    )
                    ExportActionRow(
                        label = "Карточка оценок (тёмная тема)",
                        loading = state.exportingKey == "card_dark",
                        onClick = { viewModel.exportGradeCard(darkTheme = true) },
                    )
                    ExportActionRow(
                        label = "Карточка оценок (светлая тема)",
                        loading = state.exportingKey == "card_light",
                        onClick = { viewModel.exportGradeCard(darkTheme = false) },
                    )
                    ExportActionRow(
                        label = "Конструктор обоев расписания…",
                        loading = state.exportingKey == "wp_v" || state.exportingKey == "wp_h",
                        onClick = { showWallpaperDialog = true },
                    )
                    ExportActionRow(
                        label = stringResource(R.string.settings_export_ics),
                        loading = false,
                        onClick = viewModel::exportScheduleIcs,
                    )
                    ExportActionRow(
                        label = "Расписание недели (PDF для печати)",
                        loading = state.exportingKey == "sched_pdf",
                        onClick = viewModel::exportSchedulePdf,
                    )
                    ExportActionRow(
                        label = "Заметки к урокам (Markdown)",
                        loading = false,
                        onClick = viewModel::exportNotesMarkdown,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    ExportActionRow(
                        label = "Поделиться конфигом звонков и весов",
                        loading = false,
                        onClick = viewModel::exportSchoolConfig,
                    )
                    TextButton(
                        onClick = { importSchoolConfigLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Импортировать конфиг звонков и весов", modifier = Modifier.fillMaxWidth())
                    }
                    ExportActionRow(
                        label = stringResource(R.string.settings_export_backup),
                        loading = false,
                        onClick = viewModel::exportBackupJson,
                    )
                    TextButton(
                        onClick = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.settings_import_backup), modifier = Modifier.fillMaxWidth())
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    ExportActionRow(
                        label = "Экспорт бэкапа с фото (ZIP)",
                        loading = state.exportingKey == "zip",
                        onClick = viewModel::exportBackupZip,
                    )
                    TextButton(
                        onClick = { importBackupZipLauncher.launch(arrayOf("application/zip", "*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Импорт бэкапа с фото (ZIP)", modifier = Modifier.fillMaxWidth())
                    }
                    val photoSize = DateFormatting.formatFileSize(state.photoStorageBytes) ?: "0 Б"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Локальные фото: ${state.photoStorageCount} шт. · $photoSize",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (state.photoStorageCount > 0) {
                            TextButton(onClick = viewModel::cleanupOrphanedPhotos) {
                                Text("Очистить лишние")
                            }
                        }
                    }
                }
            }

            // 7. Аккаунт и данные
            if (selectedSection == "all" || selectedSection == "account") item(key = "account") {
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
                    if (!state.isDemoMode) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Text(
                            text = "Обновление поверх сохраняет вход на портал. При полной переустановке система удаляет ключи — для переноса можно сохранить зашифрованную сессию с паролем.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(
                            onClick = { showExportSessionDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Экспортировать сессию (с паролем)", modifier = Modifier.fillMaxWidth())
                        }
                    }
                    TextButton(
                        onClick = { importSessionLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Восстановить сессию (из файла)", modifier = Modifier.fillMaxWidth())
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    TextButton(onClick = viewModel::copyDiagnosticReport, modifier = Modifier.fillMaxWidth()) {
                        Text("Скопировать диагностический отчёт", modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = viewModel::reportIssueOnGithub, modifier = Modifier.fillMaxWidth()) {
                        Text("Сообщить об ошибке (GitHub)", modifier = Modifier.fillMaxWidth())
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

            // 8. Обновления приложения
            if (selectedSection == "all" || selectedSection == "updates") item(key = "updates") {
                SettingsGroupCard(title = "Обновления") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Текущая версия", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "v${state.currentVersionName}",
                            style = MaterialTheme.typography.labelLarge.tabular().copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    SwitchRow(
                        title = "Проверять автоматически",
                        subtitle = "Тихая проверка новых релизов на GitHub раз в 12 часов",
                        checked = prefs.autoCheckUpdatesEnabled,
                        onCheckedChange = viewModel::setAutoCheckUpdates,
                    )
                    ExportActionRow(
                        label = "Проверить обновления",
                        loading = state.isCheckingUpdate,
                        onClick = viewModel::checkForUpdates,
                    )
                    state.availableUpdate?.let { update ->
                        val sizeText = DateFormatting.formatFileSize(update.apkSizeBytes)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = buildString {
                                        append("Доступна версия v${update.versionName}")
                                        if (sizeText != null) append(" · $sizeText")
                                    },
                                    style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                if (update.releaseNotes.isNotBlank()) {
                                    Text(
                                        text = update.releaseNotes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                        maxLines = 6,
                                    )
                                }
                                val progress = state.updateDownloadProgress
                                if (progress != null) {
                                    LinearProgressIndicator(
                                        progress = { progress / 100f },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "Скачивание app-release.apk: $progress%",
                                            style = MaterialTheme.typography.labelSmall.tabular(),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                        TextButton(onClick = viewModel::cancelUpdateDownload) {
                                            Text("Отмена")
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        TextButton(
                                            onClick = viewModel::skipAvailableUpdate,
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Text("Пропустить")
                                        }
                                        TextButton(
                                            onClick = viewModel::downloadAndInstallUpdate,
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Text(
                                                text = "Скачать и установить",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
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

    if (showCustomThresholdDialog) {
        CustomThresholdDialog(
            initialFormatted = DateFormatting.formatAverage(prefs.roundingThreshold),
            onSave = { value ->
                viewModel.setRoundingThreshold(value)
                showCustomThresholdDialog = false
            },
            onDismiss = { showCustomThresholdDialog = false },
        )
    }

    if (showExportSessionDialog) {
        SessionPasswordDialog(
            title = "Экспорт сессии",
            description = "Задайте пароль (от 4 символов). Файл шифруется AES-256-GCM (PBKDF2 × 210 000) и подойдёт для восстановления входа после переустановки.",
            confirmLabel = "Экспортировать",
            requireConfirmation = true,
            onConfirm = { pwd ->
                showExportSessionDialog = false
                viewModel.exportEncryptedSession(pwd)
            },
            onDismiss = { showExportSessionDialog = false },
        )
    }

    pendingImportSessionUri?.let { uri ->
        SessionPasswordDialog(
            title = "Восстановление сессии",
            description = "Введите пароль, который вы указывали при экспорте файла сессии.",
            confirmLabel = "Восстановить",
            onConfirm = { pwd ->
                pendingImportSessionUri = null
                viewModel.importEncryptedSession(uri, pwd)
            },
            onDismiss = { pendingImportSessionUri = null },
        )
    }

    state.pendingExport?.let { pending ->
        ru.granit.diary.ui.components.ExportActionDialog(
            exported = pending,
            onSave = viewModel::savePendingExportLocally,
            onShare = viewModel::sharePendingExport,
            onSetWallpaper = if (pending.title.startsWith("Обои")) {
                { flags -> viewModel.setPendingExportAsWallpaper(flags) }
            } else {
                null
            },
            onDismiss = viewModel::dismissPendingExport,
        )
    }

    if (showWallpaperDialog) {
        WallpaperConstructorDialog(
            accentColorArgb = primaryArgb,
            renderPreview = viewModel::renderWallpaperPreview,
            onExport = viewModel::exportScheduleWallpaper,
            onDismiss = { showWallpaperDialog = false },
        )
    }

    if (showBellDatePicker) {
        val initialUtc = LocalDate.now().atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
        val dateState = rememberDatePickerState(initialSelectedDateMillis = initialUtc)
        DatePickerDialog(
            onDismissRequest = { showBellDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val millis = dateState.selectedDateMillis
                        showBellDatePicker = false
                        if (millis != null) {
                            pendingBellDate = Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate()
                        }
                    },
                ) { Text("Далее") }
            },
            dismissButton = {
                TextButton(onClick = { showBellDatePicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        ) {
            DatePicker(state = dateState)
        }
    }

    pendingBellDate?.let { targetDate ->
        AlertDialog(
            onDismissRequest = { pendingBellDate = null },
            title = { Text("Профиль на ${DateFormatting.weekdayAndDate(targetDate)}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    prefs.bellProfiles.forEach { profile ->
                        TextButton(
                            onClick = {
                                viewModel.setBellProfileForDate(targetDate, profile.id)
                                pendingBellDate = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(profile.name, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    TextButton(
                        onClick = {
                            viewModel.setBellProfileForDate(targetDate, null)
                            pendingBellDate = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Сбросить (как обычно)", modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingBellDate = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (editingQuietStart || editingQuietEnd) {
        val isStart = editingQuietStart
        val initial = if (isStart) prefs.quietHoursStartMinutes else prefs.quietHoursEndMinutes
        val pickerState = rememberTimePickerState(
            initialHour = (initial / 60).coerceIn(0, 23),
            initialMinute = (initial % 60).coerceIn(0, 59),
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = {
                editingQuietStart = false
                editingQuietEnd = false
            },
            title = { Text(if (isStart) "Начало тихих часов" else "Окончание тихих часов") },
            text = { TimePicker(state = pickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val picked = pickerState.hour * 60 + pickerState.minute
                        if (isStart) {
                            viewModel.setQuietHours(picked, prefs.quietHoursEndMinutes)
                        } else {
                            viewModel.setQuietHours(prefs.quietHoursStartMinutes, picked)
                        }
                        editingQuietStart = false
                        editingQuietEnd = false
                    },
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        editingQuietStart = false
                        editingQuietEnd = false
                    },
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
