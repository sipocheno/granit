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
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.toArgb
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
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
import ru.granit.diary.ui.components.showAutoDismissSnackbar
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
    val localContext = androidx.compose.ui.platform.LocalContext.current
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
    var ringtoneTargetSubjectId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var showExportSessionDialog by remember { mutableStateOf(false) }
    var pendingImportSessionUri by remember { mutableStateOf<Uri?>(null) }
    var showCustomThresholdDialog by remember { mutableStateOf(false) }
    var draftThreshold by remember { mutableStateOf<Double?>(null) }
    var showCrashPreviewDialog by remember { mutableStateOf(false) }
    var showSchoolConfigQrDialog by remember { mutableStateOf(false) }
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

    val importNotesMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importNotesMarkdownFromUri(uri)
        }
    }

    val importQrImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importSchoolConfigFromQrUri(uri)
        }
    }

    var pendingQrCameraFile by remember { mutableStateOf<java.io.File?>(null) }
    val scanQrCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { saved ->
        val file = pendingQrCameraFile
        pendingQrCameraFile = null
        if (saved && file != null) {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                localContext,
                ru.granit.diary.data.ExportManager.authority(localContext),
                file,
            )
            viewModel.importSchoolConfigFromQrUri(uri, tempFileToDelete = file)
        } else {
            file?.delete()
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
            snackbarHostState.showAutoDismissSnackbar(cacheClearedText)
            viewModel.consumeCacheCleared()
        }
    }

    val removedProfile by viewModel.removedBellProfile.collectAsStateWithLifecycle()
    val undoLabel = stringResource(R.string.action_undo)
    LaunchedEffect(removedProfile) {
        val removal = removedProfile ?: return@LaunchedEffect
        val result = snackbarHostState.showAutoDismissSnackbar(
            message = removal.message,
            actionLabel = undoLabel,
        )
        viewModel.finishBellRemoval(removal, result == androidx.compose.material3.SnackbarResult.ActionPerformed)
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showAutoDismissSnackbar(message = msg)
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
                    "study" to stringResource(R.string.settings_section_study),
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
                AppearanceSection(
                    prefs = prefs,
                    onSetThemeMode = viewModel::setThemeMode,
                    onSetDynamicColor = viewModel::setDynamicColor,
                    onSetGradeColorScheme = viewModel::setGradeColorScheme,
                    onSetColorblindShapes = viewModel::setColorblindShapes,
                    onSetAdvancedMode = viewModel::setAdvancedMode,
                    onToggleHiddenTab = viewModel::toggleHiddenTab,
                    onSetLauncherIconPreset = viewModel::setLauncherIconPreset,
                )
            }

            // 2. Коэффициенты по типам работ
            if (selectedSection == "all" || selectedSection == "weights") item(key = "work_type_weights") {
                WeightsSection(
                    prefs = prefs,
                    workTypes = state.workTypes,
                    hasGradeWeightOverrides = state.hasGradeWeightOverrides,
                    expanded = weightsExpanded,
                    onToggleExpanded = { weightsExpanded = !weightsExpanded },
                    onSetWeight = viewModel::setWorkTypeWeight,
                    onResetWeights = viewModel::resetWorkTypeWeights,
                )
            }

            // 3. Учёба
            if (selectedSection == "all" || selectedSection == "study") item(key = "study") {
                SettingsGroupCard(title = stringResource(R.string.settings_section_study)) {
                    val displayedThreshold = draftThreshold ?: prefs.roundingThreshold
                    val thresholdPresets = listOf(4.40, 4.50, 4.60, 4.65)
                    val sliderState = rememberSliderState(
                        prefs.roundingThreshold.toFloat().coerceIn(4.40f, 4.85f),
                        0,
                        4.40f..4.85f,
                    )
                    val currentThreshold by rememberUpdatedState(prefs.roundingThreshold)
                    LaunchedEffect(sliderState) {
                        snapshotFlow { draftThreshold }
                            .filterNotNull()
                            .distinctUntilChanged()
                            .collect { step ->
                                if (kotlin.math.abs(currentThreshold - step) > 0.001) {
                                    viewModel.setRoundingThreshold(step)
                                }
                            }
                    }
                    LaunchedEffect(prefs.roundingThreshold, sliderState.isDragging) {
                        if (!sliderState.isDragging) {
                            val pending = draftThreshold
                            if (pending == null || kotlin.math.abs(prefs.roundingThreshold - pending) < 0.001) {
                                draftThreshold = null
                                val target = prefs.roundingThreshold.toFloat().coerceIn(4.40f, 4.85f)
                                if (kotlin.math.abs(sliderState.value - target) > 0.005f) {
                                    sliderState.value = target
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.settings_threshold), style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = DateFormatting.formatAverage(displayedThreshold),
                            style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        thresholdPresets.forEach { preset ->
                            FilterChip(
                                selected = kotlin.math.abs(displayedThreshold - preset) < 0.005,
                                onClick = {
                                    draftThreshold = null
                                    sliderState.value = preset.toFloat()
                                    viewModel.setRoundingThreshold(preset)
                                },
                                label = { Text(DateFormatting.formatAverage(preset)) },
                            )
                        }
                        FilterChip(
                            selected = thresholdPresets.none { kotlin.math.abs(displayedThreshold - it) < 0.005 },
                            onClick = { showCustomThresholdDialog = true },
                            label = { Text(stringResource(R.string.ui_drugoy)) },
                        )
                    }
                    Slider(
                        state = sliderState,
                        onValueChange = { raw ->
                            val snapped = (kotlin.math.round(raw * 20.0) / 20.0).coerceIn(4.40, 4.85)
                            sliderState.value = snapped.toFloat()
                            draftThreshold = snapped
                        },
                        onValueChangeFinished = {
                            val snapped = (kotlin.math.round(sliderState.value * 20.0) / 20.0).coerceIn(4.40, 4.85)
                            draftThreshold = snapped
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
                    BellsSection(
                        prefs = prefs,
                        bellProfileDates = state.bellProfileDates,
                        expanded = bellsExpanded,
                        onToggleExpanded = { bellsExpanded = !bellsExpanded },
                        onOpenDatePicker = { showBellDatePicker = true },
                        onSetBellProfileForToday = viewModel::setBellProfileForToday,
                        onSetSaturdayProfileId = viewModel::setSaturdayProfileId,
                        onSetBellProfileForDate = viewModel::setBellProfileForDate,
                        onSetCustomBellsEnabled = viewModel::setCustomBellsEnabled,
                        onApplyBellPreset = viewModel::applyBellPreset,
                        onSetBellDurations = viewModel::setBellDurations,
                        onShiftBellSlot = viewModel::shiftBellSlot,
                    )
                }
            }

            // 5. Уведомления
            if (selectedSection == "all" || selectedSection == "notify") item(key = "notifications") {
                NotificationsSection(
                    prefs = prefs,
                    subjects = state.subjects,
                    subjectSoundsExpanded = subjectSoundsExpanded,
                    onToggleSubjectSounds = { subjectSoundsExpanded = !subjectSoundsExpanded },
                    onPickSubjectSound = { subj ->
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
                    onEditQuietStart = { editingQuietStart = true },
                    onEditQuietEnd = { editingQuietEnd = true },
                    viewModel = viewModel,
                )
            }

            // 6. Экспорт и бэкап
            if (selectedSection == "all" || selectedSection == "export") item(key = "export") {
                BackupAndExportSection(
                    exportingKey = state.exportingKey,
                    backupZipProgress = state.backupZipProgress,
                    photoStorageCount = state.photoStorageCount,
                    photoStorageBytes = state.photoStorageBytes,
                    onExportGradesPdf = viewModel::exportGradesPdf,
                    onExportGradeCard = viewModel::exportGradeCard,
                    onOpenWallpaperDialog = { showWallpaperDialog = true },
                    onExportScheduleIcs = viewModel::exportScheduleIcs,
                    onExportSchedulePdf = viewModel::exportSchedulePdf,
                    onExportNotesMarkdown = viewModel::exportNotesMarkdown,
                    onImportNotesMarkdown = { importNotesMarkdownLauncher.launch(arrayOf("text/markdown", "text/plain", "*/*")) },
                    onExportSchoolConfig = viewModel::exportSchoolConfig,
                    onImportSchoolConfig = { importSchoolConfigLauncher.launch(arrayOf("application/json", "*/*")) },
                    onShowSchoolConfigQr = { showSchoolConfigQrDialog = true },
                    onExportBackupJson = viewModel::exportBackupJson,
                    onImportBackupJson = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                    onExportBackupZip = viewModel::exportBackupZip,
                    onImportBackupZip = { importBackupZipLauncher.launch(arrayOf("application/zip", "*/*")) },
                    onCleanupOrphanedPhotos = viewModel::cleanupOrphanedPhotos,
                )
            }

            // 7. Аккаунт и данные
            if (selectedSection == "all" || selectedSection == "account") item(key = "account") {
                AccountSection(
                    activeStudent = state.activeStudent,
                    activePortal = state.activePortal,
                    isDemoMode = state.isDemoMode,
                    sessionExpired = state.sessionExpired,
                    hasLastCrash = !state.lastCrashPreview.isNullOrBlank(),
                    onOpenReLogin = onOpenReLogin,
                    onOpenSwitchStudent = onOpenSwitchStudent,
                    onExportSession = { showExportSessionDialog = true },
                    onImportSession = { importSessionLauncher.launch(arrayOf("*/*")) },
                    onCopyDiagnostics = viewModel::copyDiagnosticReport,
                    onPreviewCrash = { showCrashPreviewDialog = true },
                    onClearCrash = viewModel::clearCrashLog,
                    onReportGithub = viewModel::reportIssueOnGithub,
                    onClearCache = viewModel::clearCache,
                    onLogout = viewModel::logout,
                )
            }

            // 8. Обновления приложения
            if (selectedSection == "all" || selectedSection == "updates") item(key = "updates") {
                UpdatesSection(
                    currentVersionName = state.currentVersionName,
                    autoCheckEnabled = prefs.autoCheckUpdatesEnabled,
                    isChecking = state.isCheckingUpdate,
                    availableUpdate = state.availableUpdate,
                    downloadProgress = state.updateDownloadProgress,
                    onSetAutoCheck = viewModel::setAutoCheckUpdates,
                    onCheckNow = viewModel::checkForUpdates,
                    onCancelDownload = viewModel::cancelUpdateDownload,
                    onSkipUpdate = viewModel::skipAvailableUpdate,
                    onDownloadAndInstall = viewModel::downloadAndInstallUpdate,
                )
            }
        }
    }

    if (showCustomThresholdDialog) {
        CustomThresholdDialog(
            initialFormatted = DateFormatting.formatAverage(prefs.roundingThreshold),
            onSave = { value ->
                draftThreshold = null
                viewModel.setRoundingThreshold(value)
                showCustomThresholdDialog = false
            },
            onDismiss = { showCustomThresholdDialog = false },
        )
    }

    if (showExportSessionDialog) {
        SessionPasswordDialog(
            title = "Экспорт сессии",
            description = stringResource(R.string.session_export_description),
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

    if (showCrashPreviewDialog && !state.lastCrashPreview.isNullOrBlank()) {
        AlertDialog(
            onDismissRequest = { showCrashPreviewDialog = false },
            title = { Text(stringResource(R.string.ui_posledniy_sboy)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = state.lastCrashPreview.orEmpty().take(4_000),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCrashPreviewDialog = false
                        viewModel.reportIssueOnGithub()
                    },
                ) {
                    Text(stringResource(R.string.ui_otpravit_na_github))
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            showCrashPreviewDialog = false
                            viewModel.clearCrashLog()
                        },
                    ) {
                        Text(stringResource(R.string.ui_ochistit), color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { showCrashPreviewDialog = false }) {
                        Text(stringResource(R.string.action_close))
                    }
                }
            },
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
        val todayForPicker by ru.granit.diary.data.AppClock.today.collectAsStateWithLifecycle()
        val initialUtc = todayForPicker
            .atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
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
                ) { Text(stringResource(R.string.ui_dalee)) }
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
                            Text(profile.displayName(), modifier = Modifier.fillMaxWidth())
                        }
                    }
                    TextButton(
                        onClick = {
                            viewModel.setBellProfileForDate(targetDate, null)
                            pendingBellDate = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.ui_sbrosit_kak_obychno), modifier = Modifier.fillMaxWidth())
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

    if (showSchoolConfigQrDialog) {
        SchoolConfigQrDialog(
            generateQr = viewModel::generateSchoolConfigQr,
            onScanCamera = {
                val dir = java.io.File(localContext.cacheDir, "exports").apply { mkdirs() }
                val file = java.io.File(dir, "qr_scan_${java.util.UUID.randomUUID()}.jpg")
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    localContext,
                    ru.granit.diary.data.ExportManager.authority(localContext),
                    file,
                )
                pendingQrCameraFile?.delete()
                pendingQrCameraFile = file
                scanQrCameraLauncher.launch(uri)
            },
            onPickImage = { importQrImageLauncher.launch(arrayOf("image/*")) },
            onDismiss = { showSchoolConfigQrDialog = false },
        )
    }
}
