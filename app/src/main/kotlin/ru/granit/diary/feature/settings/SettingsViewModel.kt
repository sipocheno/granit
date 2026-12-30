package ru.granit.diary.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.Toast
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.granit.diary.core.model.calculator.GradeCalculator
import ru.granit.diary.core.model.calculator.WorkTypeWeights
import ru.granit.diary.core.model.contract.DiaryError
import ru.granit.diary.core.model.contract.PortalDescriptor
import ru.granit.diary.core.model.entity.BellPresets
import ru.granit.diary.core.model.entity.BellSlot
import ru.granit.diary.core.model.entity.Student
import ru.granit.diary.core.storage.prefs.GradeColorScheme
import ru.granit.diary.core.storage.prefs.ThemeMode
import ru.granit.diary.core.storage.prefs.UserPreferences
import ru.granit.diary.core.storage.prefs.UserPreferencesStore
import ru.granit.diary.BuildConfig
import ru.granit.diary.data.AppUpdateInfo
import ru.granit.diary.data.AppClock
import ru.granit.diary.data.BackupZipHelper
import ru.granit.diary.data.ConfigExchangeHelper
import ru.granit.diary.data.CrashReporter
import ru.granit.diary.data.DateFormatting
import ru.granit.diary.data.DiaryRepository
import ru.granit.diary.data.DiarySnapshots
import ru.granit.diary.data.ExportManager
import ru.granit.diary.data.ExportedFile
import ru.granit.diary.data.LocalPhotoStore
import ru.granit.diary.data.NotesMarkdownExporter
import ru.granit.diary.data.PdfSubjectRow
import ru.granit.diary.data.ScheduleImageOrientation
import ru.granit.diary.data.SchedulePdfExporter
import ru.granit.diary.data.SessionBackupCrypto
import ru.granit.diary.data.SubjectOption
import ru.granit.diary.data.UpdateManager
import ru.granit.diary.data.WallpaperOptions
import ru.granit.diary.data.WallpaperTheme
import java.io.File
import ru.granit.diary.sync.EveningDigestScheduler
import ru.granit.diary.sync.LessonAlarmScheduler
import ru.granit.diary.sync.NotificationHelper
import ru.granit.diary.sync.SyncScheduler
import ru.granit.diary.widget.WidgetDataReader
import ru.granit.diary.widget.WidgetUpdater

data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val activeStudent: Student? = null,
    val subjects: List<SubjectOption> = emptyList(),
    val bellProfileDates: Map<Long, String> = emptyMap(),
    val workTypes: List<String> = WorkTypeWeights.DEFAULT_WORK_TYPES,
    val isDemoMode: Boolean = false,
    val sessionExpired: Boolean = false,
    val cacheClearedSignal: Boolean = false,
    val loggedOutSignal: Boolean = false,
    val statusMessage: String? = null,
    val pendingExport: ExportedFile? = null,
    val exportingKey: String? = null,
    val isCheckingUpdate: Boolean = false,
    val availableUpdate: AppUpdateInfo? = null,
    val updateDownloadProgress: Int? = null,
    val currentVersionName: String = BuildConfig.VERSION_NAME,
    val photoStorageCount: Int = 0,
    val photoStorageBytes: Long = 0L,
    val backupZipProgress: Int? = null,
    val lastCrashPreview: String? = null,
    val activePortal: PortalDescriptor? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModel(
    private val appContext: Context,
    private val repository: DiaryRepository,
    private val preferencesStore: UserPreferencesStore,
    private val updateManager: UpdateManager,
) : ViewModel() {

    private val _cacheCleared = MutableStateFlow(false)
    private val _loggedOut = MutableStateFlow(false)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _pendingExport = MutableStateFlow<ExportedFile?>(null)
    private val _exportingKey = MutableStateFlow<String?>(null)
    private val _backupZipProgress = MutableStateFlow<Int?>(null)
    private val _photoStats = MutableStateFlow(LocalPhotoStore.storageSummary(appContext))
    private val _lastCrashPreview = MutableStateFlow<String?>(null)
    private val _activePortal = MutableStateFlow<PortalDescriptor?>(null)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            _lastCrashPreview.value = CrashReporter.readLastCrash(appContext)
        }
        viewModelScope.launch {
            repository.sessionFlow.collect {
                _activePortal.value = repository.activePortalDescriptor()
            }
        }
    }

    private val studentIdFlow = DiarySnapshots.activeStudentIdFlow(repository)
    private val workTypesFlow = studentIdFlow.flatMapLatest { sid ->
        if (sid == null) flowOf(emptyList()) else repository.observeDistinctWorkTypes(sid)
    }
    private val subjectsFlow = studentIdFlow.flatMapLatest { sid ->
        if (sid == null) flowOf(emptyList()) else repository.observeSubjects(sid)
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesStore.preferencesFlow,
        repository.sessionFlow,
        combine(repository.observeStudents(), subjectsFlow, repository.observeBellProfileDates()) { st, sb, bd ->
            Triple(st, sb, bd)
        },
        workTypesFlow,
        combine(
            repository.observeSyncStatus(),
            combine(_cacheCleared, _loggedOut) { c, l -> c to l },
            combine(_statusMessage, _pendingExport, _exportingKey, _photoStats, _backupZipProgress) { m, exp, ek, ps, zp ->
                Quint(m, exp, ek, ps, zp)
            },
            combine(updateManager.state, _lastCrashPreview, _activePortal) { u, cr, portal -> Triple(u, cr, portal) },
        ) { sync, (c, l), q, (upd, crash, portal) ->
            SettingsSignals(
                sessionExpired = sync.lastError is DiaryError.SessionExpired,
                cacheCleared = c,
                loggedOut = l,
                statusMessage = q.first ?: upd.statusMessage,
                pendingExport = q.second,
                exportingKey = q.third,
                photoStats = q.fourth,
                backupZipProgress = q.fifth,
                isCheckingUpdate = upd.isChecking,
                availableUpdate = upd.availableUpdate,
                updateDownloadProgress = upd.downloadProgress,
                lastCrashPreview = crash,
                activePortal = portal,
            )
        },
    ) { prefs, session, (students, subjects, bellDates), discoveredTypes, signals ->
        val activeStudent = students.firstOrNull { it.id == session?.selectedStudentId }
            ?: students.firstOrNull()
        SettingsUiState(
            preferences = prefs,
            activeStudent = activeStudent,
            subjects = subjects,
            bellProfileDates = bellDates,
            workTypes = WorkTypeWeights.mergeWorkTypeNames(discoveredTypes),
            isDemoMode = session?.isDemoMode == true,
            sessionExpired = signals.sessionExpired,
            cacheClearedSignal = signals.cacheCleared,
            loggedOutSignal = signals.loggedOut,
            statusMessage = signals.statusMessage,
            pendingExport = signals.pendingExport,
            exportingKey = signals.exportingKey,
            isCheckingUpdate = signals.isCheckingUpdate,
            availableUpdate = signals.availableUpdate,
            updateDownloadProgress = signals.updateDownloadProgress,
            photoStorageCount = signals.photoStats.first,
            photoStorageBytes = signals.photoStats.second,
            backupZipProgress = signals.backupZipProgress,
            lastCrashPreview = signals.lastCrashPreview,
            activePortal = signals.activePortal,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            preferencesStore.setThemeMode(mode)
            WidgetUpdater.refreshAll(appContext)
        }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setDynamicColorEnabled(enabled) }
    }

    fun setGradeColorScheme(scheme: GradeColorScheme) {
        viewModelScope.launch {
            preferencesStore.setGradeColorScheme(scheme)
            WidgetUpdater.refreshAll(appContext)
        }
    }

    fun setColorblindShapes(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setColorblindShapesEnabled(enabled)
        }
    }

    fun setRoundingThreshold(threshold: Double) {
        viewModelScope.launch { preferencesStore.setRoundingThreshold(threshold.coerceIn(4.01, 4.99)) }
    }

    private val bellSettingsCoordinator by lazy {
        BellSettingsCoordinator(appContext, repository, preferencesStore)
    }
    private val notificationSettingsCoordinator by lazy {
        NotificationSettingsCoordinator(appContext, preferencesStore)
    }
    private val exportCoordinator by lazy {
        ExportCoordinator(appContext, repository, preferencesStore)
    }

    fun sendTestNotification() {
        _statusMessage.value = notificationSettingsCoordinator.sendTestNotification()
    }

    fun openBatteryOptimizationSettings() {
        notificationSettingsCoordinator.openBatteryOptimizationSettings()?.let {
            _statusMessage.value = it
        }
    }

    fun setWeekLength(days: Int) {
        viewModelScope.launch {
            preferencesStore.setShowSunday(days == 7)
            preferencesStore.setWeekDays(if (days >= 6) 6 else 5)
        }
    }

    fun setAutoSwitchMinutes(minutes: Int) {
        viewModelScope.launch { preferencesStore.setAutoSwitchTomorrowMinutes(minutes) }
    }

    fun setAdvancedMode(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setAdvancedModeEnabled(enabled) }
    }

    fun toggleHiddenTab(tabName: String) {
        viewModelScope.launch {
            val current = preferencesStore.getPreferences().hiddenTabs
            val updated = if (tabName in current) current - tabName else current + tabName
            preferencesStore.setHiddenTabs(updated)
        }
    }

    fun setLauncherIconPreset(preset: String) {
        viewModelScope.launch {
            preferencesStore.setLauncherIconPreset(preset)
            ru.granit.diary.ui.theme.LauncherIconManager.apply(appContext, preset)
            _statusMessage.value = "Иконка приложения обновлена"
        }
    }

    fun setWorkTypeWeight(workType: String, weight: Double?) {
        viewModelScope.launch {
            preferencesStore.setWorkTypeWeight(workType, weight)
            WidgetUpdater.refreshAll(appContext)
        }
    }

    fun resetWorkTypeWeights() {
        viewModelScope.launch {
            preferencesStore.resetWorkTypeWeights()
            WidgetUpdater.refreshAll(appContext)
            _statusMessage.value = "Коэффициенты по типам работ сброшены"
        }
    }

    fun setCustomBellsEnabled(enabled: Boolean) {
        viewModelScope.launch { bellSettingsCoordinator.setCustomBellsEnabled(enabled) }
    }

    fun applyBellPreset(slots: List<BellSlot>) {
        viewModelScope.launch { bellSettingsCoordinator.applyBellPreset(slots) }
    }

    fun shiftBellSlot(number: Int, deltaMinutes: Int) {
        viewModelScope.launch { bellSettingsCoordinator.shiftBellSlot(number, deltaMinutes) }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { notificationSettingsCoordinator.setNotificationsEnabled(enabled) }
    }

    fun setNotifyNewGrades(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setNotifyNewGrades(enabled) }
    }

    fun setNotifyGradeMaxValue(maxValue: Int?) {
        viewModelScope.launch { preferencesStore.setNotifyGradeMaxValue(maxValue) }
    }

    fun setBellDurations(lessonMinutes: Int, breakMinutes: Int) {
        viewModelScope.launch { bellSettingsCoordinator.setBellDurations(lessonMinutes, breakMinutes) }
    }

    fun setQuietHours(startMinutes: Int, endMinutes: Int) {
        viewModelScope.launch { preferencesStore.setQuietHours(startMinutes, endMinutes) }
    }

    fun setWidgetShowOnlyUndoneHomework(onlyUndone: Boolean) {
        viewModelScope.launch {
            preferencesStore.setWidgetShowOnlyUndoneHomework(onlyUndone)
            WidgetUpdater.refreshAll(appContext)
        }
    }

    fun setNotifyRemarks(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setNotifyRemarks(enabled) }
    }

    fun setNotifyNewHomework(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setNotifyNewHomework(enabled) }
    }

    fun setNotifyScheduleChanges(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setNotifyScheduleChanges(enabled) }
    }

    fun setEveningDigest(enabled: Boolean, minutes: Int? = null) {
        viewModelScope.launch { notificationSettingsCoordinator.setEveningDigest(enabled, minutes) }
    }

    fun setLessonTimerAccentArgb(argb: Int) {
        viewModelScope.launch { notificationSettingsCoordinator.setLessonTimerAccentArgb(argb) }
    }

    fun setLiveLessonTimer(enabled: Boolean) {
        viewModelScope.launch {
            notificationSettingsCoordinator.setLiveLessonTimer(enabled)?.let {
                _statusMessage.value = it
            }
        }
    }

    fun setSyncIntervalMinutes(minutes: Int) {
        viewModelScope.launch { notificationSettingsCoordinator.setSyncIntervalMinutes(minutes) }
    }

    fun setQuietHoursEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setQuietHoursEnabled(enabled) }
    }

    fun setQuietDuringLessons(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setQuietDuringLessonsEnabled(enabled) }
    }

    private val backupCoordinator by lazy {
        BackupCoordinator(appContext, repository)
    }

    fun exportBackupZip() {
        viewModelScope.launch {
            val studentId = uiState.value.activeStudent?.id ?: return@launch
            _exportingKey.value = "zip"
            _backupZipProgress.value = 0
            val exported = backupCoordinator.exportBackupZip(studentId) { pct ->
                _backupZipProgress.value = pct
            }
            _backupZipProgress.value = null
            _exportingKey.value = null
            _pendingExport.value = exported
        }
    }

    fun importBackupZipFromUri(uri: Uri) {
        viewModelScope.launch {
            val studentId = uiState.value.activeStudent?.id ?: return@launch
            _exportingKey.value = "zip_import"
            _backupZipProgress.value = 0
            val (msg, stats) = backupCoordinator.importBackupZipFromUri(studentId, uri) { pct ->
                _backupZipProgress.value = pct
            }
            _backupZipProgress.value = null
            _exportingKey.value = null
            _photoStats.value = stats
            _statusMessage.value = msg
        }
    }

    fun importNotesMarkdownFromUri(uri: Uri) {
        viewModelScope.launch {
            _statusMessage.value = backupCoordinator.importNotesMarkdownFromUri(uri)
        }
    }

    fun cleanupOrphanedPhotos() {
        viewModelScope.launch {
            val (removed, stats) = backupCoordinator.cleanupOrphanedPhotos()
            _photoStats.value = stats
            _statusMessage.value = if (removed > 0) {
                "Удалено неиспользуемых фото: $removed"
            } else {
                "Лишних файлов не найдено"
            }
        }
    }

    fun exportGradesPdf() {
        viewModelScope.launch {
            val student = uiState.value.activeStudent
            val studentId = student?.id ?: return@launch
            _exportingKey.value = "pdf"
            val exported = withContext(Dispatchers.IO) {
                val prefs = preferencesStore.getPreferences()
                val periods = repository.observeAcademicPeriods(studentId).firstOrNull().orEmpty()
                val explicit = repository.selectedPeriodIdFlow.value
                val active = periods.firstOrNull { it.id == explicit }
                    ?: periods.firstOrNull { it.isCurrent }
                    ?: periods.firstOrNull()
                    ?: return@withContext null
                val grades = repository.observeGradesInRange(studentId, active.startDate, active.endDate)
                    .firstOrNull().orEmpty()
                if (grades.isEmpty()) return@withContext null
                val summary = GradeCalculator.summarize(grades, prefs.roundingThreshold)
                val rows = grades
                    .groupBy { it.subjectId }
                    .values
                    .map { list ->
                        val subjName = list.first().subjectName
                        val s = GradeCalculator.summarize(list, prefs.roundingThreshold)
                        val gText = list.filter { it.isNumeric }
                            .sortedBy { it.date }
                            .joinToString(" ") { it.rawValue }
                        PdfSubjectRow(subjName, s.average, s.projectedFinal, gText)
                    }
                    .sortedBy { it.subjectName }
                ExportManager.exportGradesPdf(
                    context = appContext,
                    studentName = student.shortName,
                    periodTitle = active.fullTitle,
                    overallAverage = summary.average,
                    roundingThreshold = prefs.roundingThreshold,
                    distribution = summary.distribution,
                    rows = rows,
                )
            }
            _exportingKey.value = null
            if (exported == null) {
                _statusMessage.value = "Нет оценок за выбранный период для экспорта"
                return@launch
            }
            _pendingExport.value = exported
        }
    }

    fun exportGradeCard(darkTheme: Boolean) {
        viewModelScope.launch {
            val student = uiState.value.activeStudent
            val studentId = student?.id ?: return@launch
            _exportingKey.value = if (darkTheme) "card_dark" else "card_light"
            val exported = withContext(Dispatchers.IO) {
                val prefs = preferencesStore.getPreferences()
                val periods = repository.observeAcademicPeriods(studentId).firstOrNull().orEmpty()
                val explicit = repository.selectedPeriodIdFlow.value
                val active = periods.firstOrNull { it.id == explicit }
                    ?: periods.firstOrNull { it.isCurrent }
                    ?: periods.firstOrNull()
                    ?: return@withContext null
                val grades = repository.observeGradesInRange(studentId, active.startDate, active.endDate)
                    .firstOrNull().orEmpty()
                if (grades.isEmpty()) return@withContext null
                val summary = GradeCalculator.summarize(grades, prefs.roundingThreshold)
                val rows = grades
                    .groupBy { it.subjectId }
                    .values
                    .map { list ->
                        val subjName = list.first().subjectName
                        val s = GradeCalculator.summarize(list, prefs.roundingThreshold)
                        PdfSubjectRow(subjName, s.average, s.projectedFinal, "")
                    }
                    .sortedBy { it.subjectName }
                ExportManager.exportGradeCardPng(
                    context = appContext,
                    studentName = student.shortName,
                    periodTitle = active.fullTitle,
                    overallAverage = summary.average,
                    rows = rows,
                    darkTheme = darkTheme,
                )
            }
            _exportingKey.value = null
            if (exported == null) {
                _statusMessage.value = "Нет оценок за выбранный период для карточки"
                return@launch
            }
            _pendingExport.value = exported
        }
    }

    fun exportScheduleImage(orientation: ScheduleImageOrientation) {
        exportScheduleWallpaper(WallpaperOptions(orientation = orientation))
    }

    fun exportScheduleWallpaper(options: WallpaperOptions) {
        viewModelScope.launch {
            val student = uiState.value.activeStudent
            val studentId = student?.id ?: return@launch
            _exportingKey.value = if (options.orientation == ScheduleImageOrientation.VERTICAL) "wp_v" else "wp_h"
            val exported = withContext(Dispatchers.IO) {
                val (byDate, weekLabel) = loadWeekLessonsForExport(studentId, options.useNextWeek)
                    ?: return@withContext null
                ExportManager.exportScheduleImagePng(
                    context = appContext,
                    lessonsByDate = byDate,
                    studentName = student.shortName,
                    weekLabel = weekLabel,
                    options = options,
                )
            }
            _exportingKey.value = null
            if (exported == null) {
                _statusMessage.value = if (options.useNextWeek) {
                    "Нет уроков на следующей неделе для экспорта"
                } else {
                    "Нет уроков за текущую неделю для экспорта"
                }
                return@launch
            }
            _pendingExport.value = exported
        }
    }

    /**
     * Загружает уроки на всю неделю (Пн–Вс) и автоматически включает субботу (и воскресенье),
     * если на них есть уроки — даже если в настройках выбран 5-дневный режим.
     */
    private suspend fun loadWeekLessonsForExport(
        studentId: String,
        useNextWeek: Boolean,
    ): Pair<LinkedHashMap<LocalDate, List<ru.granit.diary.core.model.entity.Lesson>>, String>? {
        val prefs = preferencesStore.getPreferences()
        val today = AppClock.today.value
        val baseMonday = DateFormatting.mondayOf(today).let { m ->
            if (today.dayOfWeek == java.time.DayOfWeek.SUNDAY) m.plusWeeks(1) else m
        }
        val monday = if (useNextWeek) baseMonday.plusWeeks(1) else baseMonday
        val sunday = monday.plusDays(6)
        val lessons = repository.getLessonsInRange(studentId, monday, sunday)
        if (lessons.isEmpty()) return null
        val saturday = monday.plusDays(5)
        val hasSaturdayLessons = lessons.any { it.date == saturday }
        val hasSundayLessons = lessons.any { it.date == sunday }
        val daysCount = when {
            prefs.showSunday || hasSundayLessons -> 7
            prefs.weekDays == 6 || hasSaturdayLessons -> 6
            else -> 5
        }
        val endDay = monday.plusDays((daysCount - 1).toLong())
        val byDate = linkedMapOf<LocalDate, List<ru.granit.diary.core.model.entity.Lesson>>()
        (0 until daysCount).forEach { offset ->
            val d = monday.plusDays(offset.toLong())
            byDate[d] = lessons.filter { it.date == d }.sortedBy { it.number }
        }
        val weekLabel = "${DateFormatting.dayMonthShort(monday)} — ${DateFormatting.dayMonthShort(endDay)}"
        return byDate to weekLabel
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setAutoCheckUpdatesEnabled(enabled)
        }
    }

    fun checkForUpdates() = updateManager.checkNow()

    fun downloadAndInstallUpdate() = updateManager.downloadAndInstall()

    fun cancelUpdateDownload() = updateManager.cancelDownload()

    fun skipAvailableUpdate() = updateManager.skipCurrentVersion()

    fun exportEncryptedSession(password: String) {
        viewModelScope.launch {
            val session = repository.getSession()
            if (session == null || !session.isAuthorized || session.isDemoMode) {
                _statusMessage.value = "Нет активной сессии портала для экспорта"
                return@launch
            }
            if (password.length < 4) {
                _statusMessage.value = "Пароль должен содержать минимум 4 символа"
                return@launch
            }
            val exported = withContext(Dispatchers.IO) {
                try {
                    val encrypted = SessionBackupCrypto.encrypt(session, password)
                    val dir = File(appContext.cacheDir, "exports").apply { mkdirs() }
                    val file = File(dir, "granit_session_${AppClock.today.value}.granit-session")
                    file.writeText(encrypted, Charsets.UTF_8)
                    val uri = androidx.core.content.FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
                    ExportManager.exportedFromUri(file, uri, "application/octet-stream", "Зашифрованная сессия")
                } catch (_: Exception) {
                    null
                }
            }
            if (exported == null) {
                _statusMessage.value = "Не удалось зашифровать и сохранить файл сессии"
                return@launch
            }
            _pendingExport.value = exported
        }
    }

    fun importEncryptedSession(uri: Uri, password: String) {
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) {
                try {
                    appContext.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                } catch (_: Exception) {
                    null
                }
            }
            if (raw.isNullOrBlank()) {
                _statusMessage.value = "Не удалось прочитать файл сессии"
                return@launch
            }
            val decrypted = SessionBackupCrypto.decrypt(raw, password)
            decrypted.fold(
                onSuccess = { creds ->
                    repository.saveSession(creds)
                    creds.selectedStudentId?.let { sid ->
                        repository.bootstrapStudent(sid, force = true)
                    }
                    _statusMessage.value = "Сессия восстановлена — повторный вход не нужен"
                },
                onFailure = {
                    _statusMessage.value = "Неверный пароль или повреждённый файл сессии"
                },
            )
        }
    }

    fun setPendingExportAsWallpaper(flags: Int) {
        val exported = _pendingExport.value ?: return
        _pendingExport.value = null
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                ExportManager.setWallpaperFromUri(appContext, exported.uri, flags)
            }
            _statusMessage.value = res.fold(
                onSuccess = { "Обои установлены" },
                onFailure = { "Не удалось установить обои" },
            )
        }
    }

    fun setMorningBriefing(enabled: Boolean, minutesBefore: Int? = null) {
        viewModelScope.launch {
            preferencesStore.setMorningBriefing(enabled, minutesBefore)
        }
    }

    fun setSaturdayProfileId(profileId: String?) {
        viewModelScope.launch { bellSettingsCoordinator.setSaturdayProfileId(profileId) }
    }

    fun setBellProfileForDate(date: LocalDate, profileId: String?) {
        viewModelScope.launch {
            val previous = uiState.value.bellProfileDates[date.toEpochDay()]
            _statusMessage.value = bellSettingsCoordinator.setBellProfileForDate(date, profileId, previous)
        }
    }

    fun undoRemoveBellProfileDate(): Boolean {
        val (date, profileId) = bellSettingsCoordinator.takeLastRemoved() ?: return false
        setBellProfileForDate(date, profileId)
        return true
    }

    fun consumeRemovedBellProfileUndo(): Boolean = bellSettingsCoordinator.hasUndo()

    fun setBellProfileForToday(profileId: String?) = setBellProfileForDate(AppClock.today.value, profileId)

    fun togglePrioritySubject(subjectId: String) {
        viewModelScope.launch {
            preferencesStore.togglePrioritySubject(subjectId)
        }
    }

    fun setSubjectNotificationSound(subjectId: String, soundUri: String?) {
        viewModelScope.launch {
            preferencesStore.setSubjectNotificationSound(subjectId, soundUri)
            _statusMessage.value = if (soundUri.isNullOrBlank()) {
                "Восстановлен стандартный звук уведомлений"
            } else {
                "Звук уведомлений для предмета обновлён"
            }
        }
    }

    suspend fun renderWallpaperPreview(options: WallpaperOptions): android.graphics.Bitmap? {
        val student = uiState.value.activeStudent ?: return null
        return exportCoordinator.renderWallpaperPreview(student.id, student.shortName, options)
    }

    fun exportSchedulePdf() {
        viewModelScope.launch {
            val student = uiState.value.activeStudent ?: return@launch
            _exportingKey.value = "sched_pdf"
            val exported = exportCoordinator.exportSchedulePdf(student.id, student.shortName)
            _exportingKey.value = null
            if (exported == null) {
                _statusMessage.value = "Нет уроков за текущую неделю для экспорта"
                return@launch
            }
            _pendingExport.value = exported
        }
    }

    private val schoolConfigCoordinator by lazy {
        SchoolConfigCoordinator(appContext, preferencesStore)
    }

    fun exportSchoolConfig() {
        viewModelScope.launch {
            _pendingExport.value = schoolConfigCoordinator.exportToFile()
        }
    }

    fun importSchoolConfigFromUri(uri: Uri) {
        viewModelScope.launch {
            _statusMessage.value = schoolConfigCoordinator.importFromUri(uri)
        }
    }

    suspend fun generateSchoolConfigQr(): Result<android.graphics.Bitmap> =
        schoolConfigCoordinator.generateQr()

    fun importSchoolConfigFromQrUri(uri: Uri) {
        viewModelScope.launch {
            _statusMessage.value = schoolConfigCoordinator.importFromQrUri(uri)
        }
    }

    fun importSchoolConfigFromQrBitmap(bitmap: android.graphics.Bitmap) {
        viewModelScope.launch {
            _statusMessage.value = schoolConfigCoordinator.importFromQrBitmap(bitmap)
        }
    }

    fun exportNotesMarkdown() {
        viewModelScope.launch {
            _pendingExport.value = exportCoordinator.exportNotesMarkdown()
        }
    }

    fun exportScheduleIcs() {
        viewModelScope.launch {
            val student = uiState.value.activeStudent ?: return@launch
            val exported = exportCoordinator.exportScheduleIcs(student.id, student.shortName)
            if (exported == null) {
                _statusMessage.value = "Нет уроков для экспорта"
                return@launch
            }
            _pendingExport.value = exported
        }
    }

    fun exportBackupJson() {
        viewModelScope.launch {
            val studentId = uiState.value.activeStudent?.id ?: return@launch
            _pendingExport.value = backupCoordinator.exportBackupJson(studentId)
        }
    }

    fun savePendingExportLocally() {
        val exported = _pendingExport.value ?: return
        _pendingExport.value = null
        viewModelScope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                ExportManager.saveToDevice(appContext, exported)
            }
            _statusMessage.value = if (savedPath != null) {
                if (exported.isImage) "Сохранено в галерею: $savedPath" else "Сохранено: $savedPath"
            } else {
                "Не удалось сохранить файл на устройство"
            }
        }
    }

    fun sharePendingExport() {
        val exported = _pendingExport.value ?: return
        _pendingExport.value = null
        ExportManager.shareUri(appContext, exported.uri, exported.mimeType, exported.title)
    }

    fun dismissPendingExport() {
        _pendingExport.value = null
    }

    fun importBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            val studentId = uiState.value.activeStudent?.id ?: return@launch
            _statusMessage.value = backupCoordinator.importBackupJsonFromUri(studentId, uri)
        }
    }

    fun copyDiagnosticReport() {
        viewModelScope.launch {
            val studentId = repository.getSession()?.selectedStudentId
            val baseReport = repository.buildDiagnosticReport(studentId)
            val lastCrash = withContext(Dispatchers.IO) { CrashReporter.readLastCrash(appContext) }
            val report = if (lastCrash != null) {
                "$baseReport\n--- Последний сбой ---\n${lastCrash.take(3_000)}"
            } else {
                baseReport
            }
            val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Гранит — диагностика", report))
            Toast.makeText(
                appContext,
                "Диагностический отчёт скопирован",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun reportIssueOnGithub() {
        viewModelScope.launch {
            val url = withContext(Dispatchers.IO) { CrashReporter.buildGithubIssueUrl(appContext) }
            val intent = android.content.Intent(
                android.content.Intent.ACTION_VIEW,
                url.toUri(),
            ).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                appContext.startActivity(intent)
            } catch (_: Exception) {
                _statusMessage.value = "Не удалось открыть браузер"
            }
        }
    }

    fun clearCrashLog() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { CrashReporter.clearLastCrash(appContext) }
            _lastCrashPreview.value = null
            _statusMessage.value = "Журнал сбоев очищен"
        }
    }

    fun consumeStatusMessage() {
        _statusMessage.value = null
        updateManager.consumeStatusMessage()
    }

    fun clearCache() {
        viewModelScope.launch {
            repository.clearCacheOnly()
            _cacheCleared.value = true
        }
    }

    fun consumeCacheCleared() {
        _cacheCleared.value = false
    }

    fun logout() {
        viewModelScope.launch {
            repository.clearSessionAndCache()
            clearWebViewData()
            _loggedOut.value = true
        }
    }

    private fun clearWebViewData() {
        try {
            val cookieManager = CookieManager.getInstance()
            cookieManager.removeAllCookies(null)
            cookieManager.flush()
            WebStorage.getInstance().deleteAllData()
            WebView(appContext).apply {
                clearCache(true)
                clearHistory()
                destroy()
            }
        } catch (_: Exception) {
            // На некоторых устройствах без WebViewProvider игнорируем ошибку очистки
        }
    }

    fun consumeLogout() {
        _loggedOut.value = false
    }
}

private data class Quint<A, B, C, D, E>(val first: A, val second: B, val third: C, val fourth: D, val fifth: E)

private data class SettingsSignals(
    val sessionExpired: Boolean,
    val cacheCleared: Boolean,
    val loggedOut: Boolean,
    val statusMessage: String?,
    val pendingExport: ExportedFile?,
    val exportingKey: String?,
    val photoStats: Pair<Int, Long>,
    val backupZipProgress: Int?,
    val isCheckingUpdate: Boolean,
    val availableUpdate: AppUpdateInfo?,
    val updateDownloadProgress: Int?,
    val lastCrashPreview: String?,
    val activePortal: PortalDescriptor?,
)
